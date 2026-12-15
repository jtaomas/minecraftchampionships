import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.lwjgl.opengl.GL33C.*;

/**
 * owner 2026-12-15: compiles the pack's HUD text shaders with this PC's real OpenGL driver and runs them on sample glyph
 * vertices (transform feedback). Driven by resourcepack/src/hud_versions_check.py, which preprocesses the GLSL
 * (#moj_import / #include / defines) and writes the job files. Needs the LWJGL 3.3.3 jars of the Minecraft launcher
 * (core, glfw, opengl + their natives-windows) on the class path.
 *
 *   link  VS FS                         compile both stages, link them (vertex outputs must match the fragment inputs)
 *   xfb   VS VERTS UNIFORMS OUT         vertex stage alone, one point per vertex, writes gl_Position and vertexColor
 *
 * VERTS: per vertex 28 bytes little endian, vanilla text layout: float x y z, ubyte r g b a, float u v, short uv2 x y.
 * UNIFORMS: lines "mat4 NAME 16 floats (column-major)", "vec2 NAME x y", "int NAME v"; loose uniforms or std140 block
 * members alike (looked up by name). Every sampler reads a 16x16 white texture on unit 0.
 */
public final class GlCheck {
    public static void main(String[] a) throws Exception {
        if (!GLFW.glfwInit()) throw new IllegalStateException("glfwInit");
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 5);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, GLFW.GLFW_TRUE);
        long w = GLFW.glfwCreateWindow(64, 64, "hud-check", 0, 0);
        if (w == 0) throw new IllegalStateException("no GL 4.5 core context");
        GLFW.glfwMakeContextCurrent(w);
        GL.createCapabilities();
        System.out.println("GL " + glGetString(GL_VERSION) + " / " + glGetString(GL_RENDERER));
        int rc;
        try {
            rc = switch (a[0]) {
                case "link" -> link(read(a[1]), read(a[2]));
                case "xfb" -> xfb(read(a[1]), Path.of(a[2]), Path.of(a[3]), Path.of(a[4]));
                default -> throw new IllegalArgumentException(a[0]);
            };
        } finally {
            GLFW.glfwDestroyWindow(w);
            GLFW.glfwTerminate();
        }
        System.exit(rc);
    }

    private static String read(String p) throws Exception { return Files.readString(Path.of(p)); }

    private static int shader(int type, String src, String what) {
        int s = glCreateShader(type);
        glShaderSource(s, src);
        glCompileShader(s);
        String log = glGetShaderInfoLog(s).trim();
        if (glGetShaderi(s, GL_COMPILE_STATUS) == 0) {
            System.out.println("COMPILE FAILED " + what + ":\n" + log);
            return 0;
        }
        if (!log.isEmpty()) System.out.println("compile log " + what + ": " + log);
        return s;
    }

    private static int link(String vs, String fs) {
        int v = shader(GL_VERTEX_SHADER, vs, "vertex"), f = shader(GL_FRAGMENT_SHADER, fs, "fragment");
        if (v == 0 || f == 0) return 1;
        int p = glCreateProgram();
        glAttachShader(p, v);
        glAttachShader(p, f);
        glLinkProgram(p);
        String log = glGetProgramInfoLog(p).trim();
        if (glGetProgrami(p, GL_LINK_STATUS) == 0) {
            System.out.println("LINK FAILED:\n" + log);
            return 1;
        }
        System.out.println("LINK OK" + (log.isEmpty() ? "" : " (" + log + ")"));
        return 0;
    }

    private static int xfb(String vs, Path verts, Path uniforms, Path out) throws Exception {
        int v = shader(GL_VERTEX_SHADER, vs, "vertex");
        if (v == 0) return 1;
        int p = glCreateProgram();
        glAttachShader(p, v);
        glTransformFeedbackVaryings(p, new CharSequence[]{"gl_Position", "vertexColor"}, GL_INTERLEAVED_ATTRIBS);
        glLinkProgram(p);
        if (glGetProgrami(p, GL_LINK_STATUS) == 0) {
            System.out.println("LINK FAILED:\n" + glGetProgramInfoLog(p));
            return 1;
        }
        glUseProgram(p);

        byte[] vb = Files.readAllBytes(verts);
        int n = vb.length / 28;
        int vao = glGenVertexArrays();
        glBindVertexArray(vao);
        int vbo = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        ByteBuffer data = BufferUtils.createByteBuffer(vb.length);
        data.put(vb).flip();
        glBufferData(GL_ARRAY_BUFFER, data, GL_STATIC_DRAW);
        attrib(p, "Position", 3, GL_FLOAT, false, 0, false);
        attrib(p, "Color", 4, GL_UNSIGNED_BYTE, true, 12, false);
        attrib(p, "UV0", 2, GL_FLOAT, false, 16, false);
        attrib(p, "UV2", 2, GL_SHORT, false, 24, true);

        int tex = glGenTextures();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, tex);
        ByteBuffer white = BufferUtils.createByteBuffer(16 * 16 * 4);
        for (int i = 0; i < 16 * 16 * 4; i++) white.put((byte) 255);
        white.flip();
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 16, 16, 0, GL_RGBA, GL_UNSIGNED_BYTE, white);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        for (String s : new String[]{"Sampler0", "Sampler1", "Sampler2"}) {
            int loc = glGetUniformLocation(p, s);
            if (loc >= 0) glUniform1i(loc, 0);
        }

        Map<Integer, ByteBuffer> blocks = new HashMap<>();
        for (String line : Files.readAllLines(uniforms)) {
            String[] t = line.trim().split("\\s+");
            if (t.length < 3) continue;
            float[] f = new float[t.length - 2];
            for (int i = 0; i < f.length; i++) f[i] = Float.parseFloat(t[i + 2]);
            setUniform(p, t[0], t[1], f, blocks);
        }
        int binding = 0;
        for (Map.Entry<Integer, ByteBuffer> e : blocks.entrySet()) {
            int ubo = glGenBuffers();
            glBindBuffer(GL_UNIFORM_BUFFER, ubo);
            glBufferData(GL_UNIFORM_BUFFER, e.getValue(), GL_STATIC_DRAW);
            glUniformBlockBinding(p, e.getKey(), binding);
            glBindBufferBase(GL_UNIFORM_BUFFER, binding, ubo);
            binding++;
        }

        int tfo = glGenBuffers();
        glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, tfo);
        glBufferData(GL_TRANSFORM_FEEDBACK_BUFFER, (long) n * 8 * 4, GL_STATIC_READ);
        glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, tfo);
        glEnable(GL_RASTERIZER_DISCARD);
        glBeginTransformFeedback(GL_POINTS);
        glDrawArrays(GL_POINTS, 0, n);
        glEndTransformFeedback();
        glDisable(GL_RASTERIZER_DISCARD);
        glFinish();
        FloatBuffer res = BufferUtils.createFloatBuffer(n * 8);
        glGetBufferSubData(GL_TRANSFORM_FEEDBACK_BUFFER, 0, res);
        int err = glGetError();
        if (err != 0) { System.out.println("GL error " + err); return 1; }
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            StringBuilder sb = new StringBuilder();
            for (int k = 0; k < 8; k++) sb.append(k == 0 ? "" : " ").append(String.format(Locale.ROOT, "%.6f", res.get(i * 8 + k)));
            lines.add(sb.toString());
        }
        Files.write(out, lines);
        System.out.println("XFB OK " + n + " vertices");
        return 0;
    }

    private static void attrib(int p, String name, int size, int type, boolean norm, int off, boolean integer) {
        int loc = glGetAttribLocation(p, name);
        if (loc < 0) return;
        glEnableVertexAttribArray(loc);
        if (integer) glVertexAttribIPointer(loc, size, type, 28, off);
        else glVertexAttribPointer(loc, size, type, norm, 28, off);
    }

    private static void setUniform(int p, String type, String name, float[] f, Map<Integer, ByteBuffer> blocks) {
        int loc = glGetUniformLocation(p, name);
        if (loc >= 0) {
            switch (type) {
                case "mat4" -> glUniformMatrix4fv(loc, false, f);
                case "vec2" -> glUniform2f(loc, f[0], f[1]);
                case "vec4" -> glUniform4f(loc, f[0], f[1], f[2], f[3]);
                case "int" -> glUniform1i(loc, (int) f[0]);
                default -> throw new IllegalArgumentException(type);
            }
            return;
        }
        IntBuffer idx = BufferUtils.createIntBuffer(1);
        glGetUniformIndices(p, new CharSequence[]{name}, idx);
        int ui = idx.get(0);
        if (ui == GL_INVALID_INDEX) return;   // not used by this shader
        int block = glGetActiveUniformsi(p, ui, GL_UNIFORM_BLOCK_INDEX);
        int offset = glGetActiveUniformsi(p, ui, GL_UNIFORM_OFFSET);
        if (block < 0) return;
        ByteBuffer bb = blocks.computeIfAbsent(block, b -> {
            int size = glGetActiveUniformBlocki(p, b, GL_UNIFORM_BLOCK_DATA_SIZE);
            return BufferUtils.createByteBuffer(size).order(ByteOrder.nativeOrder());
        });
        if (type.equals("int")) bb.putInt(offset, (int) f[0]);
        else for (int i = 0; i < f.length; i++) bb.putFloat(offset + 4 * i, f[i]);
    }
}
