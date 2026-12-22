-- The little of KOReader that Yomu's engine asks for, so that it runs unchanged outside of it.
local root = assert(os.getenv("READING")) -- holds yomu.koplugin/, dict/, cache/
local ffi = require("ffi")
package.path = root .. "/yomu.koplugin/?.lua;" .. package.path
local P = package.preload
P["ffi/posix_h"] = function()
    ffi.cdef[[
        int open(const char *, int, ...); int close(int);
        void *mmap(void *, size_t, int, int, int, int64_t); int munmap(void *, size_t); int64_t lseek(int, int64_t, int);
        int memcmp(const void *, const void *, size_t);
        static const int O_RDONLY = 0; static const int PROT_READ = 1; static const int MAP_SHARED = 1; static const int MAP_PRIVATE = 2;
        static const int SEEK_END = 2; static const int SEEK_SET = 0;
    ]]
    return true
end
ffi.loadlib = function(name, v) return ffi.load("lib" .. name .. ".so." .. v) end
P["datastorage"] = function() return { getDataDir = function() return root end, getSettingsDir = function() return root end } end
P["logger"] = function() local f = function(...) io.stderr:write(table.concat({ ... }, " "), "\n") end return { warn = f, info = f, dbg = function() end, err = f } end
P["ffi/util"] = function() return { template = function(s) return s end } end
P["gettext"] = function() return function(s) return s end end
P["libs/libkoreader-lfs"] = function()
    local function sh(c) local p = io.popen(c); local s = p:read("*a"); p:close(); return s end
    local function q(s) return "'" .. s:gsub("'", "'\\''") .. "'" end
    return {
        mkdir = function(d) os.execute("mkdir -p " .. q(d)) return true end,
        attributes = function(f, what)
            local kind, size, at = sh("stat -L -c '%F|%s|%Y' " .. q(f) .. " 2>/dev/null"):match("^(.-)|(%d+)|(%d+)")
            if not kind then return nil end
            local a = { mode = kind == "directory" and "directory" or "file", size = tonumber(size), modification = tonumber(at) }
            if what then return a[what] end
            return a
        end,
        dir = function(d) local t, i = {}, 0; for l in sh("ls -A " .. q(d)):gmatch("[^\n]+") do t[#t + 1] = l end
            return function() i = i + 1 return t[i] end end,
    }
end
