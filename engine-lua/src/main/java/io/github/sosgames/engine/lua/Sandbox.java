package io.github.sosgames.engine.lua;

import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaClosure;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.Prototype;
import org.luaj.vm2.LuaString;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.lib.Bit32Lib;
import org.luaj.vm2.lib.DebugLib;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.StringLib;
import org.luaj.vm2.lib.TableLib;
import org.luaj.vm2.lib.VarArgFunction;
import org.luaj.vm2.lib.ZeroArgFunction;
import org.luaj.vm2.lib.jse.JseMathLib;

import java.io.ByteArrayInputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * One isolated Lua 5.2 environment.
 * Unsafe libraries are never loaded. Bytecode cannot be undumped. Each environment has its own globals.
 */
final class Sandbox {
    static final Set<String> RESERVED = Set.of(
            "_G", "_VERSION", "assert", "bit32", "collectgarbage", "error", "getmetatable",
            "ipairs", "load", "loadstring", "math", "next", "os", "package", "pairs", "pcall",
            "print", "rawequal", "rawget", "rawlen", "rawset", "require", "select", "setmetatable",
            "string", "table", "tonumber", "tostring", "type", "xpcall");

    private static boolean stringMetatableSealed;

    private Sandbox() {
    }

    static ScriptEnv open(LuaHost host, String name) {
        sealStringMetatable();
        return new ScriptEnv(host, name);
    }

    static boolean identifier(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        char first = name.charAt(0);
        if (!isLetter(first) && first != '_') {
            return false;
        }
        for (int i = 1; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!isLetter(c) && c != '_' && !isDigit(c)) {
                return false;
            }
        }
        return true;
    }

    /**
     * LuaJ shares {@code LuaString.s_metatable} across every state. Seal it before any script runs
     * so one mod cannot replace {@code ("text"):byte} for the others, and hide the table from
     * {@code getmetatable}.
     */
    private static void sealStringMetatable() {
        if (stringMetatableSealed) {
            return;
        }
        synchronized (Sandbox.class) {
            if (stringMetatableSealed) {
                return;
            }
            Globals globals = new Globals();
            globals.load(new org.luaj.vm2.lib.BaseLib());
            LuaTable packageTable = new LuaTable();
            packageTable.set("loaded", new LuaTable());
            globals.set("package", packageTable);
            globals.load(new StringLib());
            if (!(LuaString.s_metatable instanceof LuaTable metatable)) {
                throw new IllegalStateException("string metatable");
            }
            LuaValue index = metatable.get(LuaValue.INDEX);
            if (index.istable()) {
                index.set("dump", LuaValue.NIL);
            }
            metatable.set(LuaValue.METATABLE, LuaValue.valueOf("protected"));
            stringMetatableSealed = true;
        }
    }

    private static boolean isLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    /**
     * Immutable template built once per host registration shape. Later envs
     * link to it with {@code __index} instead of reinstalling every library
     * and module: global writes land in the instance table, reads fall
     * through to the shared base. The small standard library tables are
     * shallow-cloned per env (a {@code __newindex} seal cannot protect
     * existing keys), so a script patching {@code string.byte} changes only
     * its own copy. Module root tables are shallow-cloned per env too (so
     * per-script leaves such as {@code openmw.self} stay isolated); module
     * leaf tables stay shared.
     */
    static final class SharedBase {
        private static final String[] LIBRARIES = {"string", "table", "math", "bit32"};

        private final LuaTable base = new LuaTable();
        private final LuaTable loadedSeed = new LuaTable();
        private final java.util.List<String> moduleRoots;
        private final int functionCount;
        private final int moduleCount;

        private SharedBase(LuaTable templateLoaded, LuaHost host) {
            this.functionCount = host.functions().size();
            this.moduleCount = host.modules().size();
            java.util.LinkedHashSet<String> roots = new java.util.LinkedHashSet<>();
            roots.add("openmw");
            for (LuaApiModule module : host.modules()) {
                roots.add(module.name().split("\\.", -1)[0]);
            }
            this.moduleRoots = java.util.List.copyOf(roots);
            for (LuaValue key : templateLoaded.keys()) {
                String name = key.tojstring();
                if (!name.equals("package") && !name.equals("os") && !name.equals("debug")) {
                    loadedSeed.rawset(key, templateLoaded.rawget(key));
                }
            }
        }

        static SharedBase snapshot(Globals template, LuaTable templateLoaded, LuaHost host) {
            SharedBase shared = new SharedBase(templateLoaded, host);
            for (LuaValue key : template.keys()) {
                String name = key.tojstring();
                switch (name) {
                    case "_G", "_ENV", "package", "print", "load", "loadstring",
                            "require", "os", "debug", "dofile", "loadfile" -> {
                        // Per-env values, (re)installed by buildLinked.
                    }
                    default -> shared.base.rawset(key, template.rawget(key));
                }
            }
            return shared;
        }

        int functionCount() {
            return functionCount;
        }

        int moduleCount() {
            return moduleCount;
        }
    }

    static final class ScriptEnv {
        private final LuaHost host;
        private final String name;
        private Globals globals;
        private final BudgetState budget = new BudgetState();
        private LuaTable loaded;
        private LuaTable preload;
        private final LuaValue loading = new LuaTable();
        private long lastUsed;
        // Registration returned by the chunk: {engineHandlers=, eventHandlers=, interface=, interfaceName=}.
        // Kept as raw Lua values so dispatch invokes the script's own functions in its own env.
        private LuaValue engineHandlers = LuaValue.NIL;
        private LuaValue eventHandlers = LuaValue.NIL;
        private LuaValue interfaceTable = LuaValue.NIL;
        private String interfaceName;

        private ScriptEnv(LuaHost host, String name) {
            this.host = host;
            this.name = name;
            SharedBase shared = host.sharedBaseIfCurrent();
            if (shared == null) {
                buildFull();
                shared = SharedBase.snapshot(globals, loaded, host);
                host.rememberSharedBase(shared);
                // The template script runs against clones too, so its writes
                // cannot pollute the masters later envs clone from.
                cloneLibraries(shared);
            } else {
                buildLinked(shared);
            }
        }

        private void cloneLibraries(SharedBase shared) {
            for (String lib : SharedBase.LIBRARIES) {
                LuaValue master = shared.base.rawget(lib);
                if (master.istable()) {
                    LuaTable clone = new LuaTable();
                    LuaTable source = master.checktable();
                    for (LuaValue key : source.keys()) {
                        clone.rawset(key, source.rawget(key));
                    }
                    globals.rawset(lib, clone);
                }
            }
        }

        /** Env linked to the shared base: only per-instance state is installed. */
        private void buildLinked(SharedBase shared) {
            this.globals = new Globals();
            LuaC.install(globals);
            globals.undumper = null;

            LuaTable packageTable = new LuaTable();
            loaded = new LuaTable();
            preload = new LuaTable();
            packageTable.set("loaded", loaded);
            packageTable.set("preload", preload);
            globals.set("package", packageTable);
            loaded.set("package", packageTable);
            for (LuaValue key : shared.loadedSeed.keys()) {
                loaded.rawset(key, shared.loadedSeed.rawget(key));
            }

            LuaTable meta = new LuaTable();
            meta.rawset("__index", shared.base);
            globals.setmetatable(meta);
            globals.rawset("_G", globals);
            globals.rawset("_ENV", globals);
            cloneLibraries(shared);
            for (String root : shared.moduleRoots) {
                LuaValue sharedRoot = shared.base.rawget(root);
                if (sharedRoot.istable()) {
                    LuaTable clone = new LuaTable();
                    LuaTable source = sharedRoot.checktable();
                    for (LuaValue key : source.keys()) {
                        clone.rawset(key, source.rawget(key));
                    }
                    globals.rawset(root, clone);
                }
            }

            installOs();
            globals.set("dofile", LuaValue.NIL);
            globals.set("loadfile", LuaValue.NIL);
            TextLoad load = new TextLoad(globals);
            globals.set("load", load);
            globals.set("loadstring", load);
            globals.set("print", new PrintFunc(host, globals, name));

            BudgetHook hook = new BudgetHook(budget);
            hook.call(LuaValue.NIL, globals);
            globals.set("debug", LuaValue.NIL);
            loaded.set("debug", LuaValue.NIL);

            globals.set("require", new RequireFunc());
            globals.finder = filename -> null;
            globals.STDIN = new ByteArrayInputStream(new byte[0]);
            globals.STDOUT = new PrintStream(OutputStream.nullOutputStream());
            globals.STDERR = new PrintStream(OutputStream.nullOutputStream());
        }

        private void buildFull() {
            this.globals = new Globals();
            LuaC.install(globals);
            globals.undumper = null;
            globals.load(new org.luaj.vm2.lib.BaseLib());

            LuaTable packageTable = new LuaTable();
            loaded = new LuaTable();
            preload = new LuaTable();
            packageTable.set("loaded", loaded);
            packageTable.set("preload", preload);
            globals.set("package", packageTable);
            loaded.set("package", packageTable);

            globals.load(new StringLib());
            globals.load(new TableLib());
            globals.load(new Bit32Lib());
            globals.load(new JseMathLib());
            installOs();

            globals.set("dofile", LuaValue.NIL);
            globals.set("loadfile", LuaValue.NIL);
            globals.get("string").set("dump", LuaValue.NIL);
            TextLoad load = new TextLoad(globals);
            globals.set("load", load);
            globals.set("loadstring", load);
            globals.set("print", new PrintFunc(host, globals, name));

            BudgetHook hook = new BudgetHook(budget);
            hook.call(LuaValue.NIL, globals);
            globals.set("debug", LuaValue.NIL);
            loaded.set("debug", LuaValue.NIL);

            globals.set("require", new RequireFunc());
            globals.finder = filename -> null;
            globals.STDIN = new ByteArrayInputStream(new byte[0]);
            globals.STDOUT = new PrintStream(OutputStream.nullOutputStream());
            globals.STDERR = new PrintStream(OutputStream.nullOutputStream());

            for (LuaHost.NamedFn function : host.functions()) {
                installFunction(function.name(), function.function());
            }
            for (LuaApiModule module : host.modules()) {
                installModule(module);
            }
        }

        boolean arm(String scriptName) {
            boolean outermost = budget.depth == 0;
            if (outermost) {
                budget.used = 0;
                budget.limit = host.instructionLimit();
                budget.timeoutMillis = host.timeoutMillis();
                budget.deadlineNs = budget.timeoutMillis <= 0
                        ? 0L
                        : System.nanoTime() + budget.timeoutMillis * 1_000_000L;
                budget.script = scriptName;
                budget.armed = true;
            }
            budget.depth++;
            return outermost;
        }

        long disarm() {
            budget.depth--;
            if (budget.depth == 0) {
                budget.armed = false;
                lastUsed = budget.used;
                return budget.used;
            }
            return 0L;
        }

        long lastUsed() {
            return lastUsed;
        }

        boolean has(String function) {
            return function != null && globals.get(function).isfunction();
        }

        Object get(String global) {
            return LuaValues.fromLuaTolerant(globals.get(global));
        }

        // Load-split timings for ScriptLoadStats (compile vs chunk exec).
        private long lastCompileNs;
        private long lastExecNs;
        private Prototype lastCompiled;

        long lastCompileNs() {
            return lastCompileNs;
        }

        long lastExecNs() {
            return lastExecNs;
        }

        Prototype lastCompiledPrototype() {
            return lastCompiled;
        }

        List<Object> run(String source) {
            long compileStart = System.nanoTime();
            LuaValue chunk = globals.load(new StringReader(source), "@" + name, globals);
            lastCompileNs = System.nanoTime() - compileStart;
            lastCompiled = chunk instanceof LuaClosure closure ? closure.p : null;
            return invokeChunk(chunk);
        }

        /** Run an already-compiled chunk in this env (prototype cache hit; no compile time). */
        List<Object> runCompiled(Prototype prototype) {
            lastCompileNs = 0L;
            lastCompiled = prototype;
            return invokeChunk(new LuaClosure(prototype, globals));
        }

        private List<Object> invokeChunk(LuaValue chunk) {
            long execStart = System.nanoTime();
            try {
                Varargs raw = chunk.invoke();
                captureRegistration(raw.arg1());
                return LuaValues.fromVarargsTolerant(raw);
            } finally {
                lastExecNs = System.nanoTime() - execStart;
            }
        }

        List<Object> call(String function, Object[] args) {
            LuaValue value = globals.get(function);
            if (value.isnil()) {
                return List.of();
            }
            if (!value.isfunction()) {
                throw new LuaError(function + " is not a function");
            }
            return LuaValues.fromVarargsTolerant(value.invoke(LuaValues.toVarargs(args)));
        }

        boolean hasEngine(String function) {
            return inTable(engineHandlers, function);
        }

        boolean hasEvent(String function) {
            return inTable(eventHandlers, function);
        }

        String interfaceName() {
            return interfaceName;
        }

        LuaValue interfaceTable() {
            return interfaceTable;
        }

        List<Object> callEngine(String function, Object[] args) {
            return callIn(engineHandlers, function, args);
        }

        List<Object> callEvent(String function, Object[] args) {
            return callIn(eventHandlers, function, args);
        }

        private boolean inTable(LuaValue table, String function) {
            return table.istable() && table.get(function).isfunction();
        }

        private List<Object> callIn(LuaValue table, String function, Object[] args) {
            if (!table.istable()) {
                return List.of();
            }
            LuaValue value = table.get(function);
            if (value.isnil()) {
                return List.of();
            }
            if (!value.isfunction()) {
                throw new LuaError(function + " is not a function");
            }
            return LuaValues.fromVarargsTolerant(value.invoke(LuaValues.toVarargs(args)));
        }

        private void captureRegistration(LuaValue first) {
            engineHandlers = LuaValue.NIL;
            eventHandlers = LuaValue.NIL;
            interfaceTable = LuaValue.NIL;
            interfaceName = null;
            if (first == null || !first.istable()) {
                return;
            }
            LuaValue engine = first.get("engineHandlers");
            if (engine.istable()) {
                engineHandlers = engine;
            }
            LuaValue events = first.get("eventHandlers");
            if (events.istable()) {
                eventHandlers = events;
            }
            LuaValue iface = first.get("interface");
            LuaValue ifaceName = first.get("interfaceName");
            if (iface.istable() && ifaceName.isstring() && !ifaceName.tojstring().isEmpty()) {
                interfaceTable = iface;
                interfaceName = ifaceName.tojstring();
            }
        }

        /** Put another script's interface table at {@code openmw.interfaces.<name>} in this env. */
        void installInterface(String name, LuaValue table) {
            LuaValue openmw = ensureTable(null, "openmw");
            LuaValue interfaces = ensureTable(openmw, "interfaces");
            interfaces.set(name, table);
            loaded.set("openmw.interfaces", interfaces);
        }

        void installFunction(String functionName, LuaFunction function) {
            globals.set(functionName, new ApiCall(function));
        }

        void installModule(LuaApiModule module) {
            String moduleName = module.name();
            String[] parts = moduleName.split("\\.", -1);
            LuaTable table = new LuaTable();
            module.install(new ModuleBindings(table));
            if (parts.length == 1) {
                globals.set(parts[0], table);
            } else {
                LuaValue cursor = ensureTable(null, parts[0]);
                for (int i = 1; i < parts.length - 1; i++) {
                    cursor = ensureTable(cursor, parts[i]);
                }
                String leaf = parts[parts.length - 1];
                if (!cursor.get(leaf).isnil()) {
                    throw new IllegalArgumentException("duplicate api: " + moduleName);
                }
                cursor.set(leaf, table);
            }
            loaded.set(moduleName, table);
            loaded.set(ScriptPaths.canonical(moduleName), table);
        }

        private LuaValue ensureTable(LuaValue parent, String field) {
            if (parent == null) {
                LuaValue current = globals.get(field);
                if (current.isnil()) {
                    LuaTable created = new LuaTable();
                    globals.set(field, created);
                    return created;
                }
                if (!current.istable()) {
                    throw new IllegalArgumentException(field + " is not a table");
                }
                return current;
            }
            LuaValue current = parent.get(field);
            if (current.isnil()) {
                LuaTable created = new LuaTable();
                parent.set(field, created);
                return created;
            }
            if (!current.istable()) {
                throw new IllegalArgumentException(field + " is not a table");
            }
            return current;
        }

        private void installOs() {
            long started = System.nanoTime();
            LuaTable os = new LuaTable();
            os.set("clock", new ZeroArgFunction() {
                @Override
                public LuaValue call() {
                    return LuaValue.valueOf((System.nanoTime() - started) / 1_000_000_000.0);
                }
            });
            os.set("time", new ZeroArgFunction() {
                @Override
                public LuaValue call() {
                    return LuaValue.valueOf(System.currentTimeMillis() / 1000.0);
                }
            });
            globals.set("os", os);
            loaded.set("os", os);
        }

        private final class RequireFunc extends OneArgFunction {
            @Override
            public LuaValue call(LuaValue arg) {
                String raw = arg.checkjstring();
                final String path;
                try {
                    path = ScriptPaths.canonical(raw);
                } catch (IllegalArgumentException ex) {
                    throw new LuaError(ex.getMessage());
                }
                LuaValue hit = lookup(raw, path);
                if (hit == loading) {
                    throw new LuaError("loop or previous error loading module '" + raw + "'");
                }
                if (hit != null) {
                    return hit;
                }
                LuaValue preloadFn = preload.get(raw);
                if (!preloadFn.isfunction() && !raw.equals(path)) {
                    preloadFn = preload.get(path);
                }
                if (preloadFn.isfunction()) {
                    LuaValue function = preloadFn;
                    return finish(raw, path, () -> {
                        LuaValue result = function.call(arg);
                        return result.isnil() ? LuaValue.TRUE : result;
                    });
                }
                Prototype cachedModule = host.compiledPrototype(path);
                if (cachedModule != null) {
                    final Prototype cachedHit = cachedModule;
                    return finish(raw, path, () -> {
                        LuaValue result = new LuaClosure(cachedHit, globals).invoke().arg1();
                        return result.isnil() ? LuaValue.TRUE : result;
                    });
                }
                String source = host.resolver().resolve(path);
                String foundPath = path;
                if (source == null) {
                    // Folder module: <path>.lua wins, then <path>/init.lua.
                    foundPath = ScriptPaths.initFallback(path);
                    cachedModule = host.compiledPrototype(foundPath);
                    if (cachedModule != null) {
                        final Prototype cachedFound = cachedModule;
                        final String cachedPath = foundPath;
                        return finish(raw, cachedPath, () -> {
                            LuaValue result = new LuaClosure(cachedFound, globals).invoke().arg1();
                            return result.isnil() ? LuaValue.TRUE : result;
                        });
                    }
                    source = host.resolver().resolve(foundPath);
                }
                if (source == null) {
                    throw new LuaError("module '" + raw + "' not found");
                }
                final String chunkPath = foundPath;
                final String chunkSource = source;
                return finish(raw, foundPath, () -> {
                    LuaValue chunk = globals.load(new StringReader(chunkSource), "@" + chunkPath, globals);
                    if (chunk instanceof LuaClosure closure) {
                        host.putCompiledPrototype(chunkPath, closure.p);
                        host.putCompiledPrototype(path, closure.p);
                    }
                    LuaValue result = chunk.invoke().arg1();
                    return result.isnil() ? LuaValue.TRUE : result;
                });
            }

            private LuaValue lookup(String raw, String path) {
                LuaValue hit = loaded.get(raw);
                if (hit == loading) {
                    return loading;
                }
                if (!hit.isnil()) {
                    return hit;
                }
                if (!raw.equals(path)) {
                    hit = loaded.get(path);
                    if (hit == loading) {
                        return loading;
                    }
                    if (!hit.isnil()) {
                        return hit;
                    }
                }
                return null;
            }

            private LuaValue finish(String raw, String path, Supplier<LuaValue> loader) {
                loaded.set(raw, loading);
                if (!raw.equals(path)) {
                    loaded.set(path, loading);
                }
                try {
                    LuaValue result = loader.get();
                    loaded.set(raw, result);
                    if (!raw.equals(path)) {
                        loaded.set(path, result);
                    }
                    return result;
                } catch (LuaBudgetError | RuntimeException ex) {
                    loaded.set(raw, LuaValue.NIL);
                    if (!raw.equals(path)) {
                        loaded.set(path, LuaValue.NIL);
                    }
                    throw ex;
                }
            }
        }
    }

    private static final class BudgetState {
        long used;
        long limit = 1;
        long timeoutMillis;
        long deadlineNs;
        int depth;
        boolean armed;
        String script = "";
    }

    private static final class BudgetHook extends DebugLib {
        private final BudgetState state;

        private BudgetHook(BudgetState state) {
            this.state = state;
        }

        @Override
        public void onInstruction(int pc, Varargs v, int top) {
            super.onInstruction(pc, v, top);
            if (!state.armed) {
                return;
            }
            long n = ++state.used;
            if (n > state.limit) {
                throw stopped("instruction budget exceeded (" + state.limit + ")");
            }
            if (state.deadlineNs != 0L && (n & 255L) == 0L && System.nanoTime() >= state.deadlineNs) {
                throw stopped("execution timed out after " + state.timeoutMillis + "ms");
            }
        }

        private LuaBudgetError stopped(String reason) {
            int line = -1;
            try {
                line = LuaScriptException.lineOf(state.script, traceback(1));
            } catch (RuntimeException ignored) {
                line = -1;
            }
            String where = line > 0 ? state.script + ":" + line : state.script;
            return new LuaBudgetError(reason + " in " + where, line);
        }
    }

    private static final class TextLoad extends VarArgFunction {
        private final Globals globals;

        private TextLoad(Globals globals) {
            this.globals = globals;
        }

        @Override
        public Varargs invoke(Varargs args) {
            try {
                LuaValue body = readBody(args.arg(1));
                String mode = args.optjstring(3, "t");
                if (mode.indexOf('t') < 0 || isBinary(body)) {
                    return varargsOf(NIL, valueOf("binary chunks are disabled"));
                }
                String chunkname = args.optjstring(2, "=(load)");
                LuaValue env = args.optvalue(4, globals);
                if (!env.istable()) {
                    return varargsOf(NIL, valueOf("environment must be a table"));
                }
                return globals.load(new StringReader(body.tojstring()), chunkname, env.checktable());
            } catch (LuaError ex) {
                String message = ex.getMessage();
                return varargsOf(NIL, valueOf(message == null ? "load failed" : message));
            }
        }

        private static LuaValue readBody(LuaValue loader) {
            if (loader.isstring()) {
                return loader;
            }
            if (!loader.isfunction()) {
                throw new LuaError("loader must be a string or function");
            }
            LuaValue acc = LuaValue.EMPTYSTRING;
            while (true) {
                LuaValue piece = loader.call();
                if (piece.isnil() || (piece.isstring() && piece.length() == 0)) {
                    break;
                }
                if (!piece.isstring()) {
                    throw new LuaError("loader must return a string");
                }
                acc = acc.concat(piece);
            }
            return acc;
        }

        private static boolean isBinary(LuaValue value) {
            if (!value.isstring()) {
                return false;
            }
            LuaString text = value.checkstring();
            return text.m_length >= 4
                    && text.luaByte(0) == 0x1B
                    && text.luaByte(1) == 'L'
                    && text.luaByte(2) == 'u'
                    && text.luaByte(3) == 'a';
        }
    }

    private static final class PrintFunc extends VarArgFunction {
        private final LuaHost host;
        private final Globals globals;
        private final String script;

        private PrintFunc(LuaHost host, Globals globals, String script) {
            this.host = host;
            this.globals = globals;
            this.script = script;
        }

        @Override
        public Varargs invoke(Varargs args) {
            LuaValue tostring = globals.get("tostring");
            StringBuilder text = new StringBuilder();
            int n = args.narg();
            for (int i = 1; i <= n; i++) {
                if (i > 1) {
                    text.append('\t');
                }
                text.append(tostring.call(args.arg(i)).tojstring());
            }
            host.output().print(script, text.toString());
            return NONE;
        }
    }

    /** Wrap a host function as a Lua-callable value (for LuaObjectTable fields). */
    static LuaValue toJavaFunction(LuaFunction function) {
        return new ApiCall(function);
    }

    private static final class ApiCall extends VarArgFunction {
        private final LuaFunction function;

        private ApiCall(LuaFunction function) {
            this.function = function;
        }

        @Override
        public Varargs invoke(Varargs args) {
            try {
                return LuaValues.toLua(function.apply(new Args(args)));
            } catch (LuaError ex) {
                throw ex;
            } catch (RuntimeException ex) {
                String message = ex.getMessage();
                throw new LuaError(message == null || message.isEmpty() ? ex.getClass().getSimpleName() : message);
            }
        }
    }

    private static final class Args implements LuaArgs {
        private final Varargs args;

        private Args(Varargs args) {
            this.args = args;
        }

        @Override
        public int count() {
            return args.narg();
        }

        @Override
        public boolean isNil(int index) {
            return arg(index).isnil();
        }

        @Override
        public boolean bool(int index) {
            return arg(index).toboolean();
        }

        @Override
        public double number(int index) {
            LuaValue value = arg(index);
            if (value.isnil()) {
                return 0;
            }
            if (!value.isnumber()) {
                throw new LuaError("number expected, got " + value.typename());
            }
            return value.todouble();
        }

        @Override
        public String string(int index) {
            LuaValue value = arg(index);
            if (value.isnil()) {
                return "";
            }
            if (!value.isstring() && !value.isnumber()) {
                throw new LuaError("string expected, got " + value.typename());
            }
            return value.tojstring();
        }

        @Override
        public Object value(int index) {
            try {
                return LuaValues.fromLua(arg(index));
            } catch (IllegalArgumentException ex) {
                throw new LuaError(ex.getMessage());
            }
        }

        private LuaValue arg(int index) {
            if (index < 1) {
                throw new LuaError("argument index starts at 1");
            }
            return args.arg(index);
        }
    }

    private static final class ModuleBindings implements LuaBindings {
        private final LuaTable table;

        private ModuleBindings(LuaTable table) {
            this.table = table;
        }

        @Override
        public void function(String name, LuaFunction function) {
            check(name);
            if (function == null) {
                throw new IllegalArgumentException("function");
            }
            if (!table.get(name).isnil()) {
                throw new IllegalArgumentException("duplicate binding: " + name);
            }
            table.set(name, new ApiCall(function));
        }

        @Override
        public void string(String name, String value) {
            check(name);
            if (value == null) {
                throw new IllegalArgumentException("value");
            }
            table.set(name, LuaValue.valueOf(value));
        }

        @Override
        public void number(String name, double value) {
            check(name);
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("non-finite number");
            }
            table.set(name, LuaValue.valueOf(value));
        }

        @Override
        public void bool(String name, boolean value) {
            check(name);
            table.set(name, LuaValue.valueOf(value));
        }

        @Override
        public void table(String name, Consumer<LuaBindings> nested) {
            check(name);
            if (nested == null) {
                throw new IllegalArgumentException("table");
            }
            if (!table.get(name).isnil()) {
                throw new IllegalArgumentException("duplicate binding: " + name);
            }
            LuaTable child = new LuaTable();
            nested.accept(new ModuleBindings(child));
            table.set(name, child);
        }

        @Override
        public void entry(String name, Object value) {
            if (name == null) {
                throw new IllegalArgumentException("name");
            }
            if (!table.get(name).isnil()) {
                throw new IllegalArgumentException("duplicate binding: " + name);
            }
            table.set(name, LuaValues.toLua(value));
        }

        private static void check(String name) {
            if (!identifier(name)) {
                throw new IllegalArgumentException("invalid function name");
            }
        }
    }
}
