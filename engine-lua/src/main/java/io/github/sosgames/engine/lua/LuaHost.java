package io.github.sosgames.engine.lua;

import org.luaj.vm2.LuaError;
import org.luaj.vm2.Prototype;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Sandboxed Lua host. Scripts do not share globals. Games register APIs here;
 * this module does not know about a particular game.
 * Use one host from one thread.
 */
public final class LuaHost {
    public static final long DEFAULT_INSTRUCTION_LIMIT = 1_000_000L;

    private final LinkedHashMap<String, LuaScript> scripts = new LinkedHashMap<>();
    private final ArrayList<LuaApiModule> modules = new ArrayList<>();
    private final ArrayList<NamedFn> functions = new ArrayList<>();
    // Interfaces published by scripts that returned {interface=, interfaceName=}.
    // Values stay raw Lua tables so functions inside keep their owning env.
    private final LinkedHashMap<String, org.luaj.vm2.LuaValue> interfaces = new LinkedHashMap<>();
    private final LinkedHashMap<String, String> interfaceByScript = new LinkedHashMap<>();
    private long instructionLimit = DEFAULT_INSTRUCTION_LIMIT;
    private long timeoutMillis;
    private final ScriptLoadStats loadStats = new ScriptLoadStats();
    private boolean profilerEnabled;
    // Compiled chunks by VFS path (load() and require() share it). The chunk
    // re-executes in each instance's own env, so per-script mutable state
    // (require tables, globals) stays isolated; only compilation is shared.
    private final HashMap<String, Prototype> prototypeCache = new HashMap<>();

    /** True when {@code path} already compiled once, so {@code load(name, path, null, extras)} can run without source. */
    public boolean hasCompiled(String path) {
        return path != null && prototypeCache.containsKey(path);
    }

    /** Number of cached compiled chunks (scripts plus required modules). */
    public int compiledPrototypeCount() {
        return prototypeCache.size();
    }

    Prototype compiledPrototype(String path) {
        return prototypeCache.get(path);
    }

    void putCompiledPrototype(String path, Prototype prototype) {
        if (path != null && prototype != null && !path.isBlank()) {
            prototypeCache.putIfAbsent(path, prototype);
        }
    }

    /** Load/runtime statistics: cheap counters always on, runtime rows only with the profiler. */
    public ScriptLoadStats loadStats() {
        return loadStats;
    }

    /** Turn per-call runtime profiling on or off. Off by default; off is allocation-free. */
    public void setProfilerEnabled(boolean profilerEnabled) {
        this.profilerEnabled = profilerEnabled;
    }

    public boolean isProfilerEnabled() {
        return profilerEnabled;
    }
    // Shared template env, built once per registration shape (see Sandbox).
    private Sandbox.SharedBase sharedBase;

    Sandbox.SharedBase sharedBaseIfCurrent() {
        if (sharedBase == null) {
            return null;
        }
        return sharedBase.functionCount() == functions.size()
                && sharedBase.moduleCount() == modules.size() ? sharedBase : null;
    }

    void rememberSharedBase(Sandbox.SharedBase base) {
        sharedBase = base;
    }

    private LuaOutput output = LuaOutput.logger();
    private ScriptResolver resolver = ScriptResolver.empty();

    public void setInstructionLimit(long instructionLimit) {
        if (instructionLimit < 1) {
            throw new IllegalArgumentException("instruction limit must be >= 1");
        }
        this.instructionLimit = instructionLimit;
    }

    public long instructionLimit() {
        return instructionLimit;
    }

    /** {@code 0} disables the wall-clock guard. The instruction limit still applies. */
    public void setTimeoutMillis(long timeoutMillis) {
        if (timeoutMillis < 0) {
            throw new IllegalArgumentException("timeout must be >= 0");
        }
        this.timeoutMillis = timeoutMillis;
    }

    public long timeoutMillis() {
        return timeoutMillis;
    }

    public void setOutput(LuaOutput output) {
        this.output = output == null ? LuaOutput.logger() : output;
    }

    public void setResolver(ScriptResolver resolver) {
        this.resolver = resolver == null ? ScriptResolver.empty() : resolver;
    }

    public void addModule(LuaApiModule module) {
        if (module == null) {
            throw new IllegalArgumentException("module");
        }
        String name = module.name();
        checkModuleName(name);
        modules.add(module);
        for (LuaScript script : scripts.values()) {
            script.env().installModule(module);
        }
    }

    public void addModule(String name, Consumer<LuaBindings> installer) {
        if (installer == null) {
            throw new IllegalArgumentException("module");
        }
        addModule(new LuaApiModule() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public void install(LuaBindings bindings) {
                installer.accept(bindings);
            }
        });
    }

    /** Bind a global function in every current and future script. */
    public void bind(String name, LuaFunction function) {
        if (!Sandbox.identifier(name)) {
            throw new IllegalArgumentException("invalid function name");
        }
        if (function == null) {
            throw new IllegalArgumentException("function");
        }
        if (Sandbox.RESERVED.contains(name)) {
            throw new IllegalArgumentException("binding shadows a sandbox global: " + name);
        }
        if (taken(name)) {
            throw new IllegalArgumentException("duplicate api: " + name);
        }
        NamedFn named = new NamedFn(name, function);
        functions.add(named);
        for (LuaScript script : scripts.values()) {
            script.env().installFunction(name, function);
        }
    }

    public LuaScript load(String name, String source) {
        return load(name, source, List.of());
    }

    /**
     * Load with extra modules installed only in this script's env, before its
     * chunk runs (OpenMW's per-script {@code openmw.self} preload,
     * localscripts.cpp @ f4bec41). Extra modules are not added to the host
     * registry, so later scripts do not see them.
     */
    public LuaScript load(String name, String source, List<LuaApiModule> extraModules) {
        return load(name, name, source, extraModules);
    }

    /**
     * Load {@code source} as script {@code name}, attributing load statistics
     * to {@code path} (the game's VFS path; many instances can share one path).
     */
    public LuaScript load(String name, String path, String source, List<LuaApiModule> extraModules) {
        ScriptPaths.check(name);
        String earlyKey = path == null || path.isBlank() ? name : path;
        Prototype cached = prototypeCache.get(earlyKey);
        if (source == null && cached == null) {
            throw new IllegalArgumentException("source (path not compiled yet: " + earlyKey + ")");
        }
        if (scripts.containsKey(name)) {
            throw new IllegalArgumentException("duplicate script: " + name);
        }
        String pathKey = path == null || path.isBlank() ? name : path;
        long openStart = System.nanoTime();
        Sandbox.ScriptEnv env = Sandbox.open(this, name);
        installKnownInterfaces(env);
        if (extraModules != null) {
            for (LuaApiModule module : extraModules) {
                env.installModule(module);
            }
        }
        long envNs = System.nanoTime() - openStart;
        List<Object> values;
        try {
            if (source == null) {
                values = execute(name, env, null, () -> env.runCompiled(cached));
            } else {
                values = execute(name, env, null, () -> env.run(source));
                if (env.lastCompiledPrototype() != null) {
                    prototypeCache.put(pathKey, env.lastCompiledPrototype());
                }
            }
        } catch (RuntimeException ex) {
            loadStats.noteInstance(pathKey, envNs, env.lastCompileNs(), env.lastExecNs());
            throw ex;
        }
        LuaScript script = new LuaScript(this, name, pathKey, env, values);
        script.addInstructions(env.lastUsed());
        scripts.put(name, script);
        loadStats.noteInstance(pathKey, envNs, env.lastCompileNs(), env.lastExecNs());
        applyRegistration(script);
        return script;
    }

    /**
     * Replace the script's environment with a fresh one and run {@code source}.
     * APIs are installed again. The previous environment stays if compilation or execution throws.
     */
    public LuaScript reload(String name, String source) {
        LuaScript script = script(name);
        if (script == null) {
            throw new IllegalArgumentException("unknown script: " + name);
        }
        if (source == null) {
            throw new IllegalArgumentException("source");
        }
        Sandbox.ScriptEnv env = Sandbox.open(this, name);
        installKnownInterfaces(env);
        List<Object> values = execute(name, env, script, () -> env.run(source));
        if (env.lastCompiledPrototype() != null) {
            prototypeCache.put(script.path(), env.lastCompiledPrototype());
        }
        script.replace(env, values);
        applyRegistration(script);
        return script;
    }

    public LuaScript script(String name) {
        return scripts.get(name);
    }

    /** Names of interfaces published by loaded scripts, in load order. */
    public java.util.List<String> interfaceNames() {
        return java.util.List.copyOf(interfaces.keySet());
    }

    public boolean hasInterface(String interfaceName) {
        return interfaces.containsKey(interfaceName);
    }

    /**
     * Install a published interface table into one script's env at
     * {@code openmw.interfaces.<name>}. Newly loaded scripts get every
     * already-published interface automatically.
     */
    public boolean attachInterface(String scriptName, String interfaceName) {
        LuaScript target = scripts.get(scriptName);
        org.luaj.vm2.LuaValue table = interfaces.get(interfaceName);
        if (target == null || table == null) {
            return false;
        }
        target.env().installInterface(interfaceName, table);
        return true;
    }

    private void installKnownInterfaces(Sandbox.ScriptEnv env) {
        for (Map.Entry<String, org.luaj.vm2.LuaValue> entry : interfaces.entrySet()) {
            env.installInterface(entry.getKey(), entry.getValue());
        }
    }

    private void applyRegistration(LuaScript script) {
        String previous = interfaceByScript.remove(script.name());
        if (previous != null && !previous.equals(script.interfaceName())) {
            interfaces.remove(previous);
        }
        String name = script.interfaceName();
        if (name != null) {
            interfaces.put(name, script.env().interfaceTable());
            interfaceByScript.put(script.name(), name);
        }
        // Publish to every env, and give the new/changed env every known interface.
        for (LuaScript other : scripts.values()) {
            for (Map.Entry<String, org.luaj.vm2.LuaValue> entry : interfaces.entrySet()) {
                other.env().installInterface(entry.getKey(), entry.getValue());
            }
        }
    }

    public List<LuaScript> scripts() {
        return List.copyOf(scripts.values());
    }

    public int scriptCount() {
        return scripts.size();
    }

    public long instructions() {
        long total = 0;
        for (LuaScript script : scripts.values()) {
            total += script.instructions();
        }
        return total;
    }

    public int errors() {
        int total = 0;
        for (LuaScript script : scripts.values()) {
            total += script.errors();
        }
        return total;
    }

    /**
     * Run a snippet in a fresh environment that has this host's APIs, resolver, and limits.
     * It is not added to {@link #scripts()} and cannot see another script's globals.
     * Script errors are returned in the result.
     */
    public LuaResult tryEval(String source) {
        if (source == null || source.isBlank()) {
            return new LuaResult(false, List.of(), "", "missing code", 0, -1);
        }
        StringBuilder captured = new StringBuilder();
        LuaOutput saved = output;
        output = (script, message) -> {
            if (!captured.isEmpty()) {
                captured.append('\n');
            }
            captured.append(message);
            saved.print(script, message);
        };
        Sandbox.ScriptEnv env = Sandbox.open(this, "(eval)");
        try {
            List<Object> values = execute("(eval)", env, null, () -> env.run(source));
            return new LuaResult(true, values, captured.toString(), null, env.lastUsed(), -1);
        } catch (LuaScriptException ex) {
            return new LuaResult(false, List.of(), captured.toString(), ex.getMessage(), env.lastUsed(), ex.line());
        } finally {
            output = saved;
        }
    }

    List<LuaApiModule> modules() {
        return modules;
    }

    List<NamedFn> functions() {
        return functions;
    }

    LuaOutput output() {
        return output;
    }

    ScriptResolver resolver() {
        return resolver;
    }

    List<Object> execute(String scriptName, Sandbox.ScriptEnv env, LuaScript script, Chunk chunk) {
        boolean armed = false;
        boolean outermost = false;
        boolean profile = profilerEnabled && script != null;
        long profileStart = profile ? System.nanoTime() : 0L;
        boolean profileOk = false;
        try {
            outermost = env.arm(scriptName);
            armed = true;
            profile = profile && outermost;
            List<Object> values = chunk.run();
            if (outermost && script != null) {
                script.noteSuccess();
            }
            profileOk = true;
            return values;
        } catch (LuaScriptException ex) {
            throw ex;
        } catch (LuaBudgetError ex) {
            if (!outermost) {
                throw ex;
            }
            throw failed(script, scriptName, ex.line, ex.getMessage(), ex);
        } catch (LuaError ex) {
            if (!outermost) {
                throw ex;
            }
            String message = ex.getMessage() == null ? "lua error" : ex.getMessage();
            throw failed(script, scriptName, LuaScriptException.lineOf(scriptName, message), message, ex);
        } catch (RuntimeException ex) {
            if (!outermost) {
                throw ex;
            }
            String message = ex.getMessage();
            if (message == null || message.isEmpty()) {
                message = ex.getClass().getSimpleName();
            }
            throw failed(script, scriptName, -1, message, ex);
        } finally {
            if (armed) {
                long used = env.disarm();
                if (outermost && script != null) {
                    script.addInstructions(used);
                }
                if (profile) {
                    loadStats.noteRuntime(script.path(), System.nanoTime() - profileStart, used, !profileOk);
                }
            }
        }
    }

    private LuaScriptException failed(LuaScript script, String scriptName, int line, String message, Throwable cause) {
        if (script != null) {
            script.noteError(message, line);
        }
        loadStats.recordError(scriptName, script != null ? script.path() : scriptName, message, line);
        return new LuaScriptException(scriptName, line, message, cause);
    }

    private void checkModuleName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("module name");
        }
        String[] parts = name.split("\\.", -1);
        for (int i = 0; i < parts.length; i++) {
            if (!Sandbox.identifier(parts[i])) {
                throw new IllegalArgumentException("invalid module name");
            }
        }
        if (Sandbox.RESERVED.contains(parts[0])) {
            throw new IllegalArgumentException("module shadows a sandbox global: " + parts[0]);
        }
        if (taken(name)) {
            throw new IllegalArgumentException("duplicate api: " + name);
        }
    }

    private boolean taken(String name) {
        for (int i = 0; i < modules.size(); i++) {
            String existing = modules.get(i).name();
            if (existing.equals(name) || existing.startsWith(name + ".")) {
                return true;
            }
        }
        for (int i = 0; i < functions.size(); i++) {
            String existing = functions.get(i).name;
            if (existing.equals(name) || name.startsWith(existing + ".") || existing.startsWith(name + ".")) {
                return true;
            }
        }
        return false;
    }

    @FunctionalInterface
    interface Chunk {
        List<Object> run();
    }

    record NamedFn(String name, LuaFunction function) {
    }
}
