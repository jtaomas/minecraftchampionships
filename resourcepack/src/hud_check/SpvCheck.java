import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.ShadercIncludeResolveI;
import org.lwjgl.util.shaderc.ShadercIncludeResult;
import org.lwjgl.util.shaderc.ShadercIncludeResultReleaseI;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.lwjgl.util.shaderc.Shaderc.*;

/**
 * owner 2026-12-15: compiles a shader the way the 26.x client does (com.mojang.renderpearl.frontend.shaders.GlslCompiler
 * in the 26.3 jar: shaderc, target Vulkan 1.2, auto-bound uniforms, no optimisation, #include <ns:name> resolved from
 * shaders/include, pipeline defines as macros). Needs the LWJGL 3.4.3 core + shaderc jars (and natives-windows) of the
 * Minecraft launcher on the class path. Driven by resourcepack/src/hud_versions_check.py.
 *
 *   SpvCheck INCLUDE_DIR FILE vert|frag [DEFINE ...]      exit 0 = compiled, otherwise prints shaderc's error
 */
public final class SpvCheck {
    public static void main(String[] a) throws Exception {
        Path inc = Path.of(a[0]);
        String src = Files.readString(Path.of(a[1]));
        int kind = a[2].equals("vert") ? shaderc_glsl_vertex_shader : shaderc_glsl_fragment_shader;
        long compiler = shaderc_compiler_initialize();
        long opts = shaderc_compile_options_initialize();
        shaderc_compile_options_set_target_env(opts, shaderc_target_env_vulkan, 4202496);   // as GlslCompiler (Vulkan 1.2)
        shaderc_compile_options_set_auto_bind_uniforms(opts, true);
        shaderc_compile_options_set_preserve_bindings(opts, false);
        shaderc_compile_options_set_optimization_level(opts, shaderc_optimization_level_zero);
        for (int i = 3; i < a.length; i++) {
            String[] kv = a[i].split("=", 2);
            shaderc_compile_options_add_macro_definition(opts, kv[0], kv.length > 1 ? kv[1] : "");
        }
        ShadercIncludeResolveI resolve = (user, requested, type, requesting, depth) -> {
            String id = MemoryUtil.memUTF8(requested);
            String name = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
            String body, path;
            try {
                path = inc.resolve(name).toString();
                body = Files.readString(Path.of(path));
            } catch (Exception e) {
                path = "";
                body = "include not found: " + id;
            }
            ShadercIncludeResult r = ShadercIncludeResult.calloc();
            r.source_name(MemoryUtil.memUTF8(path, false));
            r.content(MemoryUtil.memUTF8(body, false));
            return r.address();
        };
        ShadercIncludeResultReleaseI release = (user, result) -> {
            ShadercIncludeResult r = ShadercIncludeResult.create(result);
            MemoryUtil.memFree(r.source_name());
            MemoryUtil.memFree(r.content());
            r.free();
        };
        shaderc_compile_options_set_include_callbacks(opts, resolve, release, 0L);
        long res;
        try (MemoryStack st = MemoryStack.stackPush()) {
            res = shaderc_compile_into_spv(compiler, st.UTF8(src, false), kind, st.UTF8(a[1]), st.UTF8("main"), opts);
        }
        int status = shaderc_result_get_compilation_status(res);
        if (status != shaderc_compilation_status_success) {
            System.out.println("SPV FAILED (" + status + "): " + shaderc_result_get_error_message(res));
        } else {
            ByteBuffer spv = shaderc_result_get_bytes(res);
            System.out.println("SPV OK " + (spv == null ? 0 : spv.remaining()) + " bytes, " + shaderc_result_get_num_warnings(res) + " warnings"
                    + (shaderc_result_get_num_warnings(res) > 0 ? ": " + shaderc_result_get_error_message(res) : ""));
        }
        shaderc_result_release(res);
        shaderc_compile_options_release(opts);
        shaderc_compiler_release(compiler);
        System.exit(status == shaderc_compilation_status_success ? 0 : 1);
    }
}
