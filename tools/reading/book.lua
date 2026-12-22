-- blocks.tsv + known.tsv -> one JSON line per sentence, made by Yomu's own engine. Called by book.py.
dofile((arg[0]:gsub("book%.lua$", "ko.lua")))
local root = os.getenv("READING")
local Text, Page = require("yomu/text"), require("yomu/page")
local Tokenizer, Lexicon, Analysis = require("yomu/tokenizer"), require("yomu/lexicon"), require("yomu/analysis")
local Structure, Context, Translate, Model = require("yomu/structure"), require("yomu/context"), require("yomu/translate"), require("yomu/model")

local function up(fn, name) for i = 1, 60 do local n, v = debug.getupvalue(fn, i); if n == name then return v end; if not n then break end end end
local split = assert(up(Page.build, "split"), "Yomu's Page.build has changed: no split")

-- what the translator and the model said before; Yomu reads it through its store
local known = {}
for l in io.lines(root .. "/known.tsv") do local k, v = l:match("^(.-)\t(.*)$"); known[(k:gsub("\\(%d%d%d)", function(d) return string.char(tonumber(d)) end))] = v end
Translate.store = { get = function(k) return known[k] end }

local tk = assert(Tokenizer.open())
local lex, failed = Lexicon.new(Lexicon.discover({ root .. "/dict" }))
for _, f in ipairs(failed) do io.stderr:write("dictionary not used: ", f.name, "\n") end
assert(lex:has("vocab"), "no JMdict")
local engine = Analysis.new(tk, lex)

local function js(v)
    if type(v) == "number" then return ("%d"):format(v) end
    if type(v) == "string" then return '"' .. v:gsub('[%c"\\]', function(c) return ("\\u%04x"):format(c:byte()) end) .. '"' end
    if #v > 0 or next(v) == nil then local o = {}; for i, x in ipairs(v) do o[i] = js(x) end return "[" .. table.concat(o, ",") .. "]" end
    local o = {}; for k, x in pairs(v) do o[#o + 1] = js(k) .. ":" .. js(x) end table.sort(o) return "{" .. table.concat(o, ",") .. "}"
end

local chars, ruby = {}, {}
local out, ask = assert(io.open(root .. "/sentences.jsonl", "w")), assert(io.open(root .. "/ask.tsv", "w"))
local bad = 0
local function flush()
    if #chars == 0 then return end
    for _, r in ipairs(split(chars)) do
        local buf, rb = {}, {}
        for k = r.first, r.last do buf[#buf + 1] = chars[k].c end
        for _, g in ipairs(ruby) do if g.first >= r.first and g.last <= r.last then rb[#rb + 1] = { start = g.first - r.first + 1, len = g.last - g.first + 1, rt = g.rt } end end
        local text, at = table.concat(buf), chars[r.first]
        local o = { c = at.chapter, d = at.doc, b = at.block, s = at.pos, t = text, r = {}, m = {}, w = {} }
        for i, g in ipairs(rb) do o.r[i] = { g.start - 1, g.len, g.rt } end
        local ok, a = pcall(engine.analyze, engine, text, rb)
        if ok and a then
            local tr, by_model = Translate:get(text)
            if tr then
                local okc = pcall(Context.refine, a, tr, { lang = "en", lookup = function(term) return Translate:word(term, "en") end })
                if not okc then pcall(Context.restore, a) end
                o.e, o.k = tr, by_model and "m" or "t"
            else
                local okr, rough = pcall(Structure.rough, a); if okr and rough then o.e, o.k = rough, "r" end
                local okt, told = pcall(Model.reading, a)
                ask:write(text, "\t", okt and told or text, "\n")
            end
            local okm, ms = pcall(Structure.meanings, a)
            if okm then for i, it in ipairs(ms) do o.m[i] = { it.first - 1, it.last - it.first + 1, it.text } end else bad = bad + 1 end
            for _, w in ipairs(a.words) do
                if w.kind == "word" or w.kind == "name" or w.kind == "number" then
                    local gloss = w.sense and w.sense.gloss or w.short or ""
                    o.w[#o.w + 1] = { w.start - 1, w.len, w.dict_form or w.lemma or w.surface, w.reading or "", gloss, w.kind, w.jlpt or 0, w.key or "" }
                end
            end
        else bad = bad + 1; io.stderr:write("not analysed: ", text, " ", tostring(a), "\n") end
        out:write(js(o), "\n")
    end
    chars, ruby = {}, {}
end
local doc, block, chapter, pos
for l in io.lines(root .. "/blocks.tsv") do
    local kind, x, y, z = l:match("^(%a)\t([^\t]*)\t?([^\t]*)\t?(.*)$")
    if kind == "B" then
        if doc and x ~= doc then flush() end
        doc, block, chapter = x, tonumber(y), tonumber(z)
        pos = 0
        if #chars > 0 then chars.fresh = true end
    else
        local first = #chars + 1
        for _, c in ipairs(Text.chars(x)) do
            chars[#chars + 1] = { c = c, new_block = chars.fresh or false, doc = tonumber(doc), block = block, chapter = chapter, pos = pos }; chars.fresh = nil; pos = pos + 1
        end
        if kind == "R" and y ~= "" and #chars >= first then ruby[#ruby + 1] = { first = first, last = #chars, rt = y } end
    end
end
flush(); out:close(); ask:close()
io.stderr:write(bad, " sentences with trouble\n")
