package ink.canvas;
import java.util.*;
import java.util.function.Function;

/** Everything the page can become. The page itself always starts blank. */
class Things {
    static final Map<String, Function<Main, Thing>> ALL = new LinkedHashMap<>();
    static {
        ALL.put("reading", Reading::new);
        ALL.put("hiragana", Hiragana::new);
        ALL.put("samuel", Samuel::new);
        ALL.put("bean", Bean::new);
        ALL.put("mayhem", m -> new Bean(m, true));
    }
}
