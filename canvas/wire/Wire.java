package ink.canvas;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.*;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.*;
import com.anthropic.helpers.BetaMessageAccumulator;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.*;
import java.io.*;
import java.util.*;
import java.util.function.Function;
import org.json.*;

/**
 * One question to Claude over the network, through Anthropic's SDK. Nothing else in the app knows the SDK, and this knows nothing of the app:
 * it is built on its own (build.sh) and loaded when it is needed (Api.wire), so only what Android itself has passes between them.
 * In: key, system, schema, turns [{text, pictures [png in base64], answer}], the last one without an answer.
 * Out: text and stop, with what it took; or trouble (key, later, network, no) and why.
 */
public class Wire implements Function<JSONObject, JSONObject> {
    static final String MODEL = "claude-opus-5-6";
    AnthropicClient client; String key;

    @Override public JSONObject apply(JSONObject q) {
        try { return ask(q); }
        catch (UnauthorizedException | PermissionDeniedException e) { return trouble("key", why(e)); }
        catch (RateLimitException | InternalServerException | SseException e) { return trouble("later", why(e)); } // the SDK has tried again before it says so
        catch (AnthropicServiceException e) { return trouble("no", why(e)); }
        catch (AnthropicIoException | UncheckedIOException | IllegalStateException e) { return trouble("network", String.valueOf(e.getMessage())); } // the last: cut off in the middle
        catch (Exception e) { return trouble("no", e.toString()); }
    }
    static JSONObject trouble(String kind, String why) { return new JSONObject(Map.of("trouble", kind, "why", why)); }
    static String why(AnthropicServiceException e) {
        try { return String.valueOf(((Map<?, ?>) e.body().convert(Map.class).get("error")).get("message")); } catch (RuntimeException x) { return String.valueOf(e.getMessage()); }
    }

    JSONObject ask(JSONObject q) throws JSONException, IOException {
        if (!q.getString("key").equals(key)) { // one connection for all pages
            if (client != null) client.close(); key = q.getString("key");
            AnthropicOkHttpClient.Builder c = AnthropicOkHttpClient.builder().apiKey(key); if (q.has("base")) c.baseUrl(q.getString("base")); client = c.build();
        }
        MessageCreateParams.Builder b = MessageCreateParams.builder().model(MODEL).maxTokens(32000).system(q.getString("system"))
            .cacheControl(BetaCacheControlEphemeral.builder().build())
            .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.MEDIUM).format(BetaJsonOutputFormat.builder()
                .schema(ObjectMappers.jsonMapper().readValue(q.getJSONObject("schema").toString(), BetaJsonOutputFormat.Schema.class)).build()).build())
            .fallbacksDefault().addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01); // if the model's safety check takes a page the wrong way, another model answers
        JSONArray turns = q.getJSONArray("turns");
        for (int i = 0; i < turns.length(); i++) {
            JSONObject t = turns.getJSONObject(i); JSONArray ps = t.getJSONArray("pictures"); List<BetaContentBlockParam> l = new ArrayList<>();
            for (int k = 0; k < ps.length(); k++) l.add(BetaContentBlockParam.ofImage(BetaImageBlockParam.builder()
                .source(BetaBase64ImageSource.builder().mediaType(BetaBase64ImageSource.MediaType.IMAGE_PNG).data(ps.getString(k)).build()).build()));
            l.add(BetaContentBlockParam.ofText(BetaTextBlockParam.builder().text(t.getString("text")).build()));
            b.addUserMessageOfContentBlockParams(l); if (t.has("answer")) b.addAssistantMessage(t.getString("answer"));
        }
        BetaMessageAccumulator all = BetaMessageAccumulator.create();
        try (StreamResponse<BetaRawMessageStreamEvent> r = client.beta().messages().createStreaming(b.build())) { r.stream().forEach(all::accumulate); }
        BetaMessage m = all.message(); BetaUsage u = m.usage(); String text = "";
        for (BetaContentBlock x : m.content()) if (x.isText()) text = x.asText().text(); // the last one holds the answer
        return new JSONObject().put("text", text).put("stop", m.stopReason().map(BetaStopReason::asString).orElse(""))
            .put("in", u.inputTokens() + u.cacheCreationInputTokens().orElse(0L)).put("cached", u.cacheReadInputTokens().orElse(0L)).put("out", u.outputTokens());
    }
}
