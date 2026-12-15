package com.dsh.doomwalker;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * OpenGL ES 2.0 低多边形 3D 渲染：落日废土、无尽公路、越野车、残骸、丧尸和补给。
 * 全部几何由单位立方体/圆柱组合绘制，不依赖贴图和外部素材。
 */
public class GameRenderer implements GLSurfaceView.Renderer {

    private static final String TAG = "DoomWalkerGL";

    private static final String MAIN_VS =
            "uniform mat4 uVP;\n" +
            "uniform mat4 uModel;\n" +
            "uniform vec3 uCamPos;\n" +
            "attribute vec3 aPos;\n" +
            "attribute vec3 aNormal;\n" +
            "varying vec3 vNormal;\n" +
            "varying float vFog;\n" +
            "void main() {\n" +
            "  vec4 wp = uModel * vec4(aPos, 1.0);\n" +
            "  vNormal = mat3(uModel) * aNormal;\n" +
            "  vFog = distance(wp.xyz, uCamPos);\n" +
            "  gl_Position = uVP * wp;\n" +
            "}\n";

    private static final String MAIN_FS =
            "precision mediump float;\n" +
            "uniform vec4 uColor;\n" +
            "uniform vec3 uLightDir;\n" +
            "uniform vec3 uFogColor;\n" +
            "uniform float uFogNear;\n" +
            "uniform float uFogFar;\n" +
            "uniform float uAmbient;\n" +
            "varying vec3 vNormal;\n" +
            "varying float vFog;\n" +
            "void main() {\n" +
            "  vec3 n = normalize(vNormal);\n" +
            "  float diff = max(dot(n, normalize(uLightDir)), 0.0);\n" +
            "  float light = uAmbient + (1.0 - uAmbient) * diff;\n" +
            "  vec3 col = uColor.rgb * light;\n" +
            "  float fog = clamp((vFog - uFogNear) / (uFogFar - uFogNear), 0.0, 1.0);\n" +
            "  col = mix(col, uFogColor, fog * 0.92);\n" +
            "  gl_FragColor = vec4(col, uColor.a);\n" +
            "}\n";

    private static final String SKY_VS =
            "attribute vec2 aPos;\n" +
            "varying vec2 vUv;\n" +
            "void main() {\n" +
            "  vUv = aPos;\n" +
            "  gl_Position = vec4(aPos, 0.999, 1.0);\n" +
            "}\n";

    private static final String SKY_FS =
            "precision mediump float;\n" +
            "varying vec2 vUv;\n" +
            "uniform vec3 uTop;\n" +
            "uniform vec3 uBottom;\n" +
            "uniform vec3 uSunColor;\n" +
            "uniform vec2 uSunPos;\n" +
            "uniform float uHaze;\n" +
            "void main() {\n" +
            "  float t = clamp(vUv.y * 0.5 + 0.56, 0.0, 1.0);\n" +
            "  vec3 col = mix(uBottom, uTop, t);\n" +
            "  // 地平线附近的橙色尘霾\n" +
            "  col += vec3(0.22, 0.10, 0.03) * uHaze * (1.0 - smoothstep(-0.20, 0.35, vUv.y));\n" +
            "  vec2 p = vec2(vUv.x, vUv.y * 0.86);\n" +
            "  float d = distance(p, uSunPos);\n" +
            "  col += uSunColor * (1.0 - smoothstep(0.04, 0.46, d)) * 0.70;\n" +
            "  col += uSunColor * 0.20 * (1.0 - smoothstep(0.0, 0.12, d));\n" +
            "  gl_FragColor = vec4(col, 1.0);\n" +
            "}\n";

    private static final float FOG_R = 0.58f, FOG_G = 0.36f, FOG_B = 0.23f;

    private final GameEngine engine;

    private int mainProgram, skyProgram;
    private int hPos, hNormal, hVP, hModel, hCamPos, hColor, hLightDir, hFogColor, hFogNear, hFogFar;
    private int hSkyPos, hSkyTop, hSkyBottom, hSkySunColor, hSkySunPos, hHaze;
    private int hAmbient;

    private int cubeVbo, cylinderVbo, sphereVbo, skyVbo;
    private int cubeCount, cylinderCount, sphereCount;

    private float aspect = 1.7f;
    private final float[] proj = new float[16];
    private final float[] view = new float[16];
    private final float[] vp = new float[16];
    private final float[] skyTop = new float[3];
    private final float[] skyBottom = new float[3];
    private final float[] sunColor = new float[3];
    private final float[] sunPos = new float[2];
    private final float[] fogCol = new float[3];
    private float ambient = 0.36f;
    private float haze = 1f;
    private final float[] parent = new float[16];
    private final float[] model = new float[16];
    private final float[] composed = new float[16];
    private final float[] wheelBase = new float[16];

    private long lastNanos;
    private float sceneTime;
    private float carPitch; // 平滑的车身俯仰角（加速抬头/刹车点头）

    public GameRenderer(GameEngine engine) {
        this.engine = engine;
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthFunc(GLES20.GL_LEQUAL);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glClearColor(FOG_R, FOG_G, FOG_B, 1f);

        mainProgram = buildProgram(MAIN_VS, MAIN_FS);
        skyProgram = buildProgram(SKY_VS, SKY_FS);
        hPos = GLES20.glGetAttribLocation(mainProgram, "aPos");
        hNormal = GLES20.glGetAttribLocation(mainProgram, "aNormal");
        hVP = GLES20.glGetUniformLocation(mainProgram, "uVP");
        hModel = GLES20.glGetUniformLocation(mainProgram, "uModel");
        hCamPos = GLES20.glGetUniformLocation(mainProgram, "uCamPos");
        hColor = GLES20.glGetUniformLocation(mainProgram, "uColor");
        hLightDir = GLES20.glGetUniformLocation(mainProgram, "uLightDir");
        hFogColor = GLES20.glGetUniformLocation(mainProgram, "uFogColor");
        hFogNear = GLES20.glGetUniformLocation(mainProgram, "uFogNear");
        hFogFar = GLES20.glGetUniformLocation(mainProgram, "uFogFar");
        hAmbient = GLES20.glGetUniformLocation(mainProgram, "uAmbient");

        hSkyPos = GLES20.glGetAttribLocation(skyProgram, "aPos");
        hSkyTop = GLES20.glGetUniformLocation(skyProgram, "uTop");
        hSkyBottom = GLES20.glGetUniformLocation(skyProgram, "uBottom");
        hSkySunColor = GLES20.glGetUniformLocation(skyProgram, "uSunColor");
        hSkySunPos = GLES20.glGetUniformLocation(skyProgram, "uSunPos");
        hHaze = GLES20.glGetUniformLocation(skyProgram, "uHaze");

        cubeVbo = uploadMesh(buildCube());
        cylinderVbo = uploadMesh(buildCylinder());
        sphereVbo = uploadMesh(buildSphere());
        skyVbo = uploadMesh(buildSkyQuad());
        cubeCount = 36;
        cylinderCount = 240;
        sphereCount = 1080;
        lastNanos = 0L;
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        GLES20.glViewport(0, 0, width, height);
        aspect = height > 0 ? (float) width / (float) height : 1.7f;
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        if (engine.consumeMenuRequest()) engine.goToMenu();
        if (engine.consumeStartRequest()) engine.startNewRun();

        long now = System.nanoTime();
        float dt;
        if (lastNanos == 0L) dt = 0f;
        else dt = (now - lastNanos) / 1000000000f;
        lastNanos = now;
        if (dt < 0f) dt = 0f;
        if (dt > 0.05f) dt = 0.05f;
        sceneTime += dt;

        if (engine.state == GameEngine.STATE_PLAY) engine.update(dt);

        // 车身俯仰平滑过渡（加速抬头、刹车点头）
        float targetPitch = (engine.state == GameEngine.STATE_PLAY && !engine.onFoot)
                ? ((engine.inputGas && !engine.inputBrake ? 1.7f : 0f)
                    + (engine.inputBrake ? -2.4f : 0f))
                : 0f;
        carPitch += (targetPitch - carPitch) * Math.min(1f, dt * 8f);

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        computeDayNight();
        drawSky();

        float camX, camY, camZ, lookX, lookY, lookZ, fov;
        if (engine.firstPerson && !engine.onFoot) {
            // 驾驶第一人称：镜头在驾驶座，看向车头前方，随车身俯仰与颠簸
            float fwx = engine.forwardX();
            float fwz = engine.forwardZ();
            double yawRad = Math.toRadians(engine.carYaw);
            float cosY = (float) Math.cos(yawRad);
            float sinY = (float) Math.sin(yawRad);
            float speedNorm = Math.min(1f, engine.speed / 20f);
            float bounce = (float) (Math.sin(sceneTime * 16f) * 0.045f
                    + Math.sin(sceneTime * 7.3f) * 0.028f) * speedNorm;
            float seatLx = -0.42f, seatLy = 1.52f, seatLz = -0.30f;
            camX = engine.carX + seatLx * cosY + seatLz * sinY;
            camY = seatLy + bounce;
            camZ = engine.carZ - seatLx * sinY + seatLz * cosY;
            lookX = camX + fwx * 30f;
            lookY = camY + carPitch * 0.5f;
            lookZ = camZ + fwz * 30f;
            fov = 72f + Math.min(20f, engine.speed) * 0.15f;
        } else if (engine.firstPerson && engine.onFoot) {
            // 步行第一人称：镜头在角色眼睛，看向角色朝向
            camX = engine.footX;
            camY = 1.72f;
            camZ = engine.footZ;
            float fwx = -((float) Math.sin(Math.toRadians(engine.footYaw)));
            float fwz = -((float) Math.cos(Math.toRadians(engine.footYaw)));
            lookX = camX + fwx * 30f;
            lookY = camY;
            lookZ = camZ + fwz * 30f;
            fov = 70f;
        } else if (engine.onFoot) {
            // 步行第三人称：镜头绕角色旋转，朝向由手指滑动（camYaw）控制
            float fx = engine.footX;
            float fz = engine.footZ;
            float a = (float) Math.toRadians(engine.camYaw);
            float sinA = (float) Math.sin(a);
            float cosA = (float) Math.cos(a);
            camX = fx + sinA * 7.4f;
            camY = 3.6f;
            camZ = fz + cosA * 7.4f;
            lookX = fx - sinA * 4.4f;
            lookY = 1.15f;
            lookZ = fz - cosA * 4.4f;
            fov = 60f;
        } else {
            // 驾驶第三人称：中等追尾视角，物品从雾中迎面靠近（透视放大）
            float fwx = engine.forwardX();
            float fwz = engine.forwardZ();
            camX = engine.carX - fwx * 10.8f;
            camY = 5.0f;
            camZ = engine.carZ - fwz * 10.8f;
            lookX = engine.carX + fwx * 7.5f;
            lookY = 1.35f;
            lookZ = engine.carZ + fwz * 7.5f;
            fov = 56f + Math.min(32f, engine.speed) * 0.20f;
        }
        Matrix.setLookAtM(view, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f);

        Matrix.perspectiveM(proj, 0, fov, aspect, 0.5f, 260f);
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0);

        GLES20.glUseProgram(mainProgram);
        GLES20.glUniformMatrix4fv(hVP, 1, false, vp, 0);
        GLES20.glUniform3f(hCamPos, camX, camY, camZ);
        GLES20.glUniform3f(hLightDir, 0.46f, 0.82f, 0.34f);
        GLES20.glUniform3f(hFogColor, fogCol[0], fogCol[1], fogCol[2]);
        GLES20.glUniform1f(hFogNear, 18f);
        GLES20.glUniform1f(hFogFar, 110f);
        GLES20.glUniform1f(hAmbient, ambient);

        drawGroundAndRoad();
        drawRoadsideProps();
        drawWorldItems();
        if (engine.firstPerson && !engine.onFoot) {
            drawFirstPersonInterior();
        } else if (engine.firstPerson && engine.onFoot) {
            drawCar();
            drawFirstPersonHands();
        } else {
            drawCar();
            if (engine.onFoot) drawPlayer();
        }

        // 简单的 GL 错误检查（开发时发现着色器/缓冲问题）
        int err = GLES20.glGetError();
        if (err != GLES20.GL_NO_ERROR) Log.w(TAG, "GL error " + err);
    }

    // ---------------------------------------------------------------
    // 着色器 / 网格
    // ---------------------------------------------------------------
    private int buildProgram(String vs, String fs) {
        int v = compile(GLES20.GL_VERTEX_SHADER, vs);
        int f = compile(GLES20.GL_FRAGMENT_SHADER, fs);
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, v);
        GLES20.glAttachShader(p, f);
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) {
            Log.e(TAG, "link error: " + GLES20.glGetProgramInfoLog(p));
        }
        GLES20.glDeleteShader(v);
        GLES20.glDeleteShader(f);
        return p;
    }

    private int compile(int type, String src) {
        int sh = GLES20.glCreateShader(type);
        GLES20.glShaderSource(sh, src);
        GLES20.glCompileShader(sh);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(sh, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            Log.e(TAG, "shader error: " + GLES20.glGetShaderInfoLog(sh));
        }
        return sh;
    }

    private FloatBuffer emptyBuffer(int floats) {
        return ByteBuffer.allocateDirect(floats * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    private FloatBuffer buildCube() {
        FloatBuffer b = emptyBuffer(36 * 6);
        // +X, -X, +Y, -Y, +Z, -Z
        addQuad(b, 0.5f, -0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f, 0.5f, 0.5f, 0.5f, -0.5f, 0.5f, 1, 0, 0);
        addQuad(b, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f, -0.5f, -0.5f, -0.5f, -0.5f, -1, 0, 0);
        addQuad(b, -0.5f, 0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, -0.5f, 0, 1, 0);
        addQuad(b, -0.5f, -0.5f, 0.5f, -0.5f, -0.5f, -0.5f, 0.5f, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0, -1, 0);
        addQuad(b, -0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f, 0.5f, 0.5f, 0.5f, -0.5f, 0.5f, 0.5f, 0, 0, 1);
        addQuad(b, 0.5f, -0.5f, -0.5f, -0.5f, -0.5f, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0, 0, -1);
        b.position(0);
        return b;
    }

    private void addQuad(FloatBuffer b,
                         float x1, float y1, float z1, float x2, float y2, float z2,
                         float x3, float y3, float z3, float x4, float y4, float z4,
                         float nx, float ny, float nz) {
        float[] pts = {x1, y1, z1, x2, y2, z2, x3, y3, z3, x1, y1, z1, x3, y3, z3, x4, y4, z4};
        for (int i = 0; i < pts.length; i += 3) {
            b.put(pts[i]); b.put(pts[i + 1]); b.put(pts[i + 2]);
            b.put(nx); b.put(ny); b.put(nz);
        }
    }

    private FloatBuffer buildCylinder() {
        int sides = 20;
        float radius = 1f, half = 0.5f;
        FloatBuffer b = emptyBuffer(sides * 12 * 6);
        // 侧面：每段两个三角形
        for (int i = 0; i < sides; i++) {
            double a0 = i * Math.PI * 2.0 / sides;
            double a1 = (i + 1) * Math.PI * 2.0 / sides;
            float x0 = (float) Math.cos(a0) * radius, z0 = (float) Math.sin(a0) * radius;
            float x1 = (float) Math.cos(a1) * radius, z1 = (float) Math.sin(a1) * radius;
            float n0x = (float) Math.cos(a0), n0z = (float) Math.sin(a0);
            float n1x = (float) Math.cos(a1), n1z = (float) Math.sin(a1);
            put(b, x0, half, z0, n0x, 0, n0z);
            put(b, x0, -half, z0, n0x, 0, n0z);
            put(b, x1, -half, z1, n1x, 0, n1z);
            put(b, x0, half, z0, n0x, 0, n0z);
            put(b, x1, -half, z1, n1x, 0, n1z);
            put(b, x1, half, z1, n1x, 0, n1z);
        }
        // 两个盖子
        for (int side = -1; side <= 1; side += 2) {
            float y = half * side;
            float ny = side;
            for (int i = 0; i < sides; i++) {
                double a0 = i * Math.PI * 2.0 / sides;
                double a1 = (i + 1) * Math.PI * 2.0 / sides;
                float x0 = (float) Math.cos(a0) * radius, z0 = (float) Math.sin(a0) * radius;
                float x1 = (float) Math.cos(a1) * radius, z1 = (float) Math.sin(a1) * radius;
                if (side > 0) {
                    put(b, 0, y, 0, 0, ny, 0);
                    put(b, x0, y, z0, 0, ny, 0);
                    put(b, x1, y, z1, 0, ny, 0);
                } else {
                    put(b, 0, y, 0, 0, ny, 0);
                    put(b, x1, y, z1, 0, ny, 0);
                    put(b, x0, y, z0, 0, ny, 0);
                }
            }
        }
        b.position(0);
        return b;
    }

    private FloatBuffer buildSphere() {
        int lat = 10, lon = 18;
        FloatBuffer b = emptyBuffer(lat * lon * 6 * 6);
        for (int i = 0; i < lat; i++) {
            double t0 = Math.PI * i / lat;
            double t1 = Math.PI * (i + 1) / lat;
            float y0 = (float) Math.cos(t0), y1 = (float) Math.cos(t1);
            float r0 = (float) Math.sin(t0), r1 = (float) Math.sin(t1);
            for (int j = 0; j < lon; j++) {
                double p0 = Math.PI * 2.0 * j / lon;
                double p1 = Math.PI * 2.0 * (j + 1) / lon;
                float x00 = (float) (r0 * Math.cos(p0)), z00 = (float) (r0 * Math.sin(p0));
                float x01 = (float) (r0 * Math.cos(p1)), z01 = (float) (r0 * Math.sin(p1));
                float x10 = (float) (r1 * Math.cos(p0)), z10 = (float) (r1 * Math.sin(p0));
                float x11 = (float) (r1 * Math.cos(p1)), z11 = (float) (r1 * Math.sin(p1));
                put(b, x00, y0, z00, x00, y0, z00);
                put(b, x10, y1, z10, x10, y1, z10);
                put(b, x11, y1, z11, x11, y1, z11);
                put(b, x00, y0, z00, x00, y0, z00);
                put(b, x11, y1, z11, x11, y1, z11);
                put(b, x01, y0, z01, x01, y0, z01);
            }
        }
        b.position(0);
        return b;
    }

    private void put(FloatBuffer b, float x, float y, float z, float nx, float ny, float nz) {
        b.put(x); b.put(y); b.put(z); b.put(nx); b.put(ny); b.put(nz);
    }

    private FloatBuffer buildSkyQuad() {
        FloatBuffer b = emptyBuffer(8);
        b.put(-1f).put(-1f).put(1f).put(-1f).put(-1f).put(1f).put(1f).put(1f);
        b.position(0);
        return b;
    }

    private int uploadMesh(FloatBuffer b) {
        int[] id = new int[1];
        GLES20.glGenBuffers(1, id, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, id[0]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, b.capacity() * 4, b, GLES20.GL_STATIC_DRAW);
        return id[0];
    }

    private void computeDayNight() {
        float sh = engine.sunHeight(); // -1 午夜 .. 1 正午，0 日出/日落地平线
        // 关键帧
        final float[] topDay = {0.22f, 0.47f, 0.78f};
        final float[] topDawn = {0.42f, 0.28f, 0.22f};
        final float[] topNight = {0.02f, 0.03f, 0.10f};
        final float[] botDay = {0.78f, 0.85f, 0.90f};
        final float[] botDawn = {0.96f, 0.52f, 0.26f};
        final float[] botNight = {0.05f, 0.06f, 0.15f};
        final float[] fogDawn = {0.45f, 0.28f, 0.18f};
        final float[] fogDay = {0.58f, 0.36f, 0.23f};
        final float[] fogNight = {0.06f, 0.07f, 0.12f};

        if (sh >= 0f) {
            float k = clamp01(sh);
            lerp3(skyTop, topDawn, topDay, k);
            lerp3(skyBottom, botDawn, botDay, k);
            lerp3(fogCol, fogDawn, fogDay, k);
        } else {
            float k = clamp01(-sh);
            lerp3(skyTop, topDawn, topNight, k);
            lerp3(skyBottom, botDawn, botNight, k);
            lerp3(fogCol, fogDawn, fogNight, k);
        }

        // 太阳 / 月亮
        sunPos[0] = 0.32f;
        if (sh > -0.03f) {
            // 太阳：日出到正午到日落
            sunPos[1] = sh * 0.85f - 0.12f;
            float warmth = clamp01(sh);
            sunColor[0] = 1.0f;
            sunColor[1] = 0.55f + 0.35f * warmth;
            sunColor[2] = 0.22f + 0.08f * warmth;
        } else {
            // 月亮：冷白
            sunPos[1] = 0.25f + (-sh) * 0.45f;
            sunColor[0] = 0.78f;
            sunColor[1] = 0.84f;
            sunColor[2] = 0.96f;
        }

        // 环境光：黑夜暗，白天亮
        ambient = 0.10f + 0.26f * clamp01((sh + 1f) * 0.5f);
        haze = clamp01((sh + 1f) * 0.5f);
    }

    private float clamp01(float v) { return v < 0f ? 0f : (v > 1f ? 1f : v); }

    private void lerp3(float[] out, float[] a, float[] b, float k) {
        out[0] = a[0] + (b[0] - a[0]) * k;
        out[1] = a[1] + (b[1] - a[1]) * k;
        out[2] = a[2] + (b[2] - a[2]) * k;
    }

    private void drawSky() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthMask(false);
        GLES20.glUseProgram(skyProgram);
        GLES20.glUniform3f(hSkyTop, skyTop[0], skyTop[1], skyTop[2]);
        GLES20.glUniform3f(hSkyBottom, skyBottom[0], skyBottom[1], skyBottom[2]);
        GLES20.glUniform3f(hSkySunColor, sunColor[0], sunColor[1], sunColor[2]);
        GLES20.glUniform2f(hSkySunPos, sunPos[0], sunPos[1]);
        GLES20.glUniform1f(hHaze, haze);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, skyVbo);
        GLES20.glEnableVertexAttribArray(hSkyPos);
        GLES20.glVertexAttribPointer(hSkyPos, 2, GLES20.GL_FLOAT, false, 8, 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDepthMask(true);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
    }

    // ---------------------------------------------------------------
    // 场景
    // ---------------------------------------------------------------
    private void drawGroundAndRoad() {
        float c = engine.carZ;
        float roadLen = 500f;
        // 大片沙地
        part(null, 0f, -0.28f, c, 280f, 0.5f, roadLen, 0xFF896542, 0, 0, 0, false);
        for (int i = 0; i < 4; i++) {
            float sx = 48f + i * 30f;
            float z = c - 52f - i * 44f;
            part(null, sx, 0.01f, z, 27f, 0.22f, 36f, i % 2 == 0 ? 0xFF96714B : 0xFF7C5B3C,
                    0, 0, 0, false);
            part(null, -sx, 0.01f, z, 27f, 0.22f, 36f, i % 2 == 0 ? 0xFF8E6943 : 0xFF775537,
                    0, 0, 0, false);
        }
        // 公路
        part(null, 0f, -0.02f, c, GameEngine.ROAD_HALF * 2f, 0.10f, roadLen, 0xFF393733, 0, 0, 0, false);
        // 路肩
        part(null, -(GameEngine.ROAD_HALF + 0.22f), -0.01f, c, 0.28f, 0.13f, roadLen, 0xFFB29662, 0, 0, 0, false);
        part(null, (GameEngine.ROAD_HALF + 0.22f), -0.01f, c, 0.28f, 0.13f, roadLen, 0xFFB29662, 0, 0, 0, false);
        // 公路上两条褪色边线
        part(null, -3.65f, 0.035f, c, 0.12f, 0.02f, roadLen, 0xFFB59A5D, 0, 0, 0, false);
        part(null, 3.65f, 0.035f, c, 0.12f, 0.02f, roadLen, 0xFFB59A5D, 0, 0, 0, false);

        // 中间虚线：按世界 z 平铺，车开动/掉头时都跟随
        float seg = 13f;
        float phase = ((c % seg) + seg) % seg;
        int base = (int) Math.floor(c / seg);
        for (int i = -18; i < 18; i++) {
            float z = (base + i) * seg + phase;
            part(null, 0f, 0.04f, z, 0.16f, 0.02f, 4.6f, 0xFFD0AD62, 0, 0, 0, false);
        }
    }

    private float hash(int n, int salt) {
        int x = n * 374761393 + salt * 668265263;
        x = (x ^ (x >>> 13)) * 1274126177;
        x = x ^ (x >>> 16);
        return (x & 0x7fffffff) / 2147483647f;
    }

    private void drawRoadsideProps() {
        float c = engine.carZ;
        float seg = 24f;
        float phase = ((c % seg) + seg) % seg;
        int base = (int) Math.floor(c / seg);
        for (int i = -9; i < 9; i++) {
            int n = base + i;
            float z = n * seg + phase;
            if (Math.abs(z - c) > 235f) continue;
            drawSide(n, z, -1);
            drawSide(n, z, 1);
        }

        // 远处的地平线剪影：大块废墟，略微带雾
        float seg2 = 55f;
        float phase2 = ((c % seg2) + seg2) % seg2;
        int base2 = (int) Math.floor(c / seg2);
        for (int i = -4; i < 4; i++) {
            int n = base2 + i;
            float z = n * seg2 + phase2 - 50f;
            if (Math.abs(z - c) > 240f) continue;
            float side = (i % 2 == 0) ? -1f : 1f;
            float h = 7f + hash(n, 99) * 13f;
            float x = side * (23f + hash(n, 98) * 20f);
            part(null, x, h * 0.5f, z, 5f + hash(n, 97) * 4f, h, 4f + hash(n, 96) * 4f,
                    0xFF4A4038, 0, 0, 0, false);
        }
    }

    private float worldSideX(float h2, int side) {
        float x = 6.5f + h2 * 18.5f; // 6.5..25，散布在废土上，避开公路
        return side < 0 ? -x : x;
    }

    private void drawSide(int n, float z, int side) {
        float h1 = hash(n, side * 7 + 1);
        float h2 = hash(n, side * 7 + 2);
        float h3 = hash(n, side * 7 + 3);
        if (h1 < 0.22f) {
            // 枯树
            float x = worldSideX(h2, side);
            float height = 2.4f + h3 * 2.6f;
            part(null, x, height * 0.5f, z, 0.22f, height, 0.22f, 0xFF3E2B1E, 0, 0, 0, false);
            part(null, x + 0.55f, height * 0.78f, z, 1.2f, 0.14f, 0.16f, 0xFF3E2B1E, 0, 0, 24f, false);
            part(null, x - 0.45f, height * 0.6f, z + 0.1f, 0.95f, 0.12f, 0.14f, 0xFF3E2B1E, 0, 0, -32f, false);
            part(null, x + 0.2f, height * 0.9f, z, 0.8f, 0.12f, 0.13f, 0xFF3E2B1E, 0, 0, 55f, false);
        } else if (h1 < 0.47f) {
            // 石块
            float x = worldSideX(h2, side);
            float s = 0.6f + h3 * 1.6f;
            part(null, x, s * 0.4f, z, s * 1.4f, s * 0.8f, s * 1.1f, 0xFF655C50,
                    h2 * 20f, h3 * 30f, 0f, false);
        } else if (h1 < 0.62f) {
            // 路旁废弃车辆
            float x = worldSideX(h2, side);
            drawStaticWreck(x, z, side * 8f + h3 * 12f, 0.86f);
        } else if (h1 < 0.78f) {
            // 电线杆
            float x = worldSideX(h2, side);
            part(null, x, 2.6f, z, 0.18f, 5.2f, 0.18f, 0xFF372B24, 0, 0, 0, false);
            part(null, x, 4.9f, z, 2.2f, 0.14f, 0.14f, 0xFF372B24, 0, 0, 0, false);
            part(null, x - 0.8f, 4.75f, z, 0.12f, 0.4f, 0.12f, 0xFF8D7C64, 0, 0, 0, false);
            part(null, x + 0.8f, 4.75f, z, 0.12f, 0.4f, 0.12f, 0xFF8D7C64, 0, 0, 0, false);
        } else if (h1 < 0.90f) {
            // 沙丘/土堆
            float x = worldSideX(h2, side);
            float s = 3.0f + h3 * 5f;
            part(null, x, 0.25f, z, s * 2.2f, s * 0.5f, s * 1.6f, 0xFF7B5A3D, 0, 0, 0, false);
        }
    }

    private void drawStaticWreck(float x, float z, float rotY, float scale) {
        Matrix.setIdentityM(parent, 0);
        Matrix.translateM(parent, 0, x, 0f, z);
        Matrix.rotateM(parent, 0, rotY, 0f, 1f, 0f);
        float s = scale;
        // 锈蚀废弃汽车：底盘 + 车身 + 引擎盖 + 驾驶舱 + 车窗 + 凹陷车顶 + 后备箱 + 保险杠 + 轮子
        // 底盘
        part(parent, 0f, 0.42f * s, 0f, 1.85f * s, 0.26f * s, 4.0f * s, 0xFF241B15, 0, 0, 0, false);
        // 车身主体
        part(parent, 0f, 0.72f * s, 0.05f * s, 1.85f * s, 0.40f * s, 3.6f * s, 0xFF6B4A32, 0, 0, 0, false);
        // 引擎盖
        part(parent, 0f, 0.90f * s, -1.32f * s, 1.70f * s, 0.18f * s, 1.05f * s, 0xFF8A5A38, 0, 0, 0, false);
        // 驾驶舱（中部凸起）
        part(parent, 0f, 1.06f * s, 0.45f * s, 1.55f * s, 0.50f * s, 1.55f * s, 0xFF6B4A32, 0, 0, 0, false);
        // 前挡风 + 后窗（深色破玻璃）
        part(parent, 0f, 1.10f * s, -0.10f * s, 1.35f * s, 0.30f * s, 0.08f * s, 0xFF1A2328, 0, 0, 0, false);
        part(parent, 0f, 1.10f * s, 1.00f * s, 1.35f * s, 0.30f * s, 0.08f * s, 0xFF1A2328, 0, 0, 0, false);
        // 凹陷车顶
        part(parent, 0f, 1.32f * s, 0.45f * s, 1.42f * s, 0.10f * s, 1.45f * s, 0xFF8A5A38, 0, 0, 0, false);
        // 后备箱
        part(parent, 0f, 0.84f * s, 1.58f * s, 1.70f * s, 0.24f * s, 0.85f * s, 0xFF8A5A38, 0, 0, 0, false);
        // 保险杠
        part(parent, 0f, 0.46f * s, -1.95f * s, 1.95f * s, 0.20f * s, 0.14f * s, 0xFF2A211A, 0, 0, 0, false);
        part(parent, 0f, 0.46f * s, 1.95f * s, 1.95f * s, 0.20f * s, 0.14f * s, 0xFF2A211A, 0, 0, 0, false);
        // 四个轮子
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                part(parent, sx * 0.95f * s, 0.34f * s, sz * 1.30f * s, 0.34f * s, 0.22f * s, 0.34f * s, 0xFF141210, 0, 0, 90f, true);
                part(parent, sx * 1.02f * s, 0.34f * s, sz * 1.30f * s, 0.15f * s, 0.15f * s, 0.15f * s, 0xFF5A5148, 0, 0, 90f, true);
            }
        }
        // 锈斑/破损
        part(parent, 0.45f * s, 0.95f * s, -0.7f * s, 0.5f * s, 0.14f * s, 0.6f * s, 0xFF7A4A28, 0, 0, 18f, false);
        part(parent, -0.5f * s, 0.90f * s, 1.1f * s, 0.42f * s, 0.10f * s, 0.5f * s, 0xFF5A3A20, 0, 0, -14f, false);
    }

    private void drawWorldItems() {
        float focusZ = engine.onFoot ? engine.footZ : engine.carZ;
        for (int i = 0; i < engine.items.size(); i++) {
            GameEngine.Item it = engine.items.get(i);
            if (Math.abs(it.z - focusZ) > 245f) continue;
            float bob = (float) Math.sin(sceneTime * 3.2f + it.phase) * 0.10f;
            if (it.type == GameEngine.ITEM_FUEL) {
                part(null, it.x, 0.66f + bob, it.z, 0.42f, 0.48f, 0.42f, 0xFFB8442A, 0, 0, 0, true);
                part(null, it.x, 1.14f + bob, it.z, 0.40f, 0.12f, 0.30f, 0xFF3B2A20, 0, 0, 0, false);
                part(null, it.x, 1.28f + bob, it.z - 0.10f, 0.28f, 0.16f, 0.10f, 0xFF2B231D, 0, 0, 0, false);
                part(null, it.x, 2.45f + bob, it.z, 0.26f, 0.38f, 0.26f, 0xFFFFD15A,
                        sceneTime * 150f + it.phase * 20f, 0, 0, false);
                part(null, it.x, 2.45f + bob, it.z, 0.14f, 0.46f, 0.14f, 0xFFFFE69A,
                        sceneTime * -120f, 0, 0, false);
            } else if (it.type == GameEngine.ITEM_REPAIR) {
                part(null, it.x, 0.58f + bob, it.z, 0.76f, 0.56f, 0.56f, 0xFFD7D2C3, 0, 0, 0, false);
                part(null, it.x, 0.58f + bob, it.z - 0.29f, 0.40f, 0.14f, 0.03f, 0xFFC8392E, 0, 0, 0, false);
                part(null, it.x, 0.58f + bob, it.z - 0.29f, 0.14f, 0.40f, 0.03f, 0xFFC8392E, 0, 0, 0, false);
                part(null, it.x, 2.35f + bob, it.z, 0.28f, 0.42f, 0.28f, 0xFF7DE07D,
                        sceneTime * 120f, 0, 0, false);
            } else if (it.type == GameEngine.ITEM_WRECK) {
                drawStaticWreck(it.x, it.z, 0f, 0.96f);
            } else if (it.type == GameEngine.ITEM_CACHE) {
                drawSupplyCache(it.x, it.z, bob, it.phase);
            } else if (it.type == GameEngine.ITEM_MEDKIT) {
                // 白色医疗箱 + 红十字 + 蓝色信标（恢复角色生命）
                part(null, it.x, 0.52f + bob, it.z, 0.66f, 0.34f, 0.46f, 0xFFEDEDEA, 0, 0, 0, false);
                part(null, it.x, 0.52f + bob, it.z - 0.22f, 0.40f, 0.10f, 0.03f, 0xFFD23A30, 0, 0, 0, false);
                part(null, it.x, 0.52f + bob, it.z - 0.22f, 0.10f, 0.40f, 0.03f, 0xFFD23A30, 0, 0, 0, false);
                part(null, it.x, 2.30f + bob, it.z, 0.28f, 0.42f, 0.28f, 0xFF5BB8FF,
                        sceneTime * 120f, 0, 0, false);
            } else if (it.type == GameEngine.ITEM_FOOD) {
                // 食物：铁皮罐头（横躺）+ 金色信标
                part(null, it.x, 0.42f + bob, it.z, 0.30f, 0.38f, 0.58f, 0xFFB04428, 0, 0, 0, false);
                part(null, it.x, 0.42f + bob, it.z + 0.28f, 0.14f, 0.40f, 0.02f, 0xFFD8B45C, 0, 0, 0, false);
                part(null, it.x, 2.05f + bob, it.z, 0.24f, 0.36f, 0.24f, 0xFFFFC14F,
                        sceneTime * 110f + it.phase, 0, 0, false);
                part(null, it.x, 2.05f + bob, it.z, 0.12f, 0.44f, 0.12f, 0xFFFFE69A,
                        -sceneTime * 120f, 0, 0, false);
            } else if (it.type == GameEngine.ITEM_WATER) {
                // 水：蓝色水瓶（立着）+ 青色信标
                part(null, it.x, 0.48f + bob, it.z, 0.34f, 0.64f, 0.34f, 0xFF5FB8E8, 0, 0, 0, false);
                part(null, it.x, 0.14f + bob, it.z, 0.34f, 0.08f, 0.34f, 0xFF3B8BB8, 0, 0, 0, false);
                part(null, it.x, 0.84f + bob, it.z, 0.18f, 0.08f, 0.18f, 0xFFD8D8D0, 0, 0, 0, false);
                part(null, it.x, 2.30f + bob, it.z, 0.26f, 0.40f, 0.26f, 0xFF4FC9E8,
                        sceneTime * 115f + it.phase, 0, 0, false);
                part(null, it.x, 2.30f + bob, it.z, 0.12f, 0.48f, 0.12f, 0xFF9CE9F7,
                        -sceneTime * 125f, 0, 0, false);
            } else {
                drawZombie(it.x, it.z, it.phase, bob);
            }
        }
    }

    private void drawSupplyCache(float x, float z, float bob, float phase) {
        // 路肩物资箱：木箱 + 深色铁箍 + 可在远处看到的绿色信标
        part(null, x, 0.40f, z, 0.95f, 0.70f, 0.70f, 0xFF6A4A2B, 0, 0, 0, false);
        part(null, x, 0.79f, z, 1.02f, 0.12f, 0.78f, 0xFF33261A, 0, 0, 0, false);
        part(null, x - 0.31f, 0.42f, z, 0.10f, 0.74f, 0.75f, 0xFF2B2118, 0, 0, 0, false);
        part(null, x + 0.31f, 0.42f, z, 0.10f, 0.74f, 0.75f, 0xFF2B2118, 0, 0, 0, false);
        part(null, x, 0.46f, z - 0.365f, 0.34f, 0.18f, 0.05f, 0xFFE0B458, 0, 0, 0, false);
        part(null, x, 1.62f + bob * 0.7f, z, 0.23f, 0.34f, 0.23f, 0xFF9CE287,
                sceneTime * 110f + phase, 0, 0, false);
        part(null, x, 1.62f + bob * 0.7f, z, 0.12f, 0.46f, 0.12f, 0xFFC7F7B1,
                -sceneTime * 135f, 0, 0, false);
    }

    private void drawPlayer() {
        float px = engine.footX;
        float pz = engine.footZ;
        boolean walking = engine.inputLeft || engine.inputRight || engine.inputGas || engine.inputBrake
                || engine.walkAxisX != 0f || engine.walkAxisY != 0f;
        float stride = walking ? (float) Math.sin(sceneTime * 10.5f) : 0f;
        float bobY = walking ? Math.abs((float) Math.sin(sceneTime * 10.5f)) * 0.035f : 0f;
        Matrix.setIdentityM(parent, 0);
        Matrix.translateM(parent, 0, px, bobY, pz);
        Matrix.rotateM(parent, 0, engine.footYaw, 0f, 1f, 0f);

        int pants = 0xFF2F3F48;
        int jacket = 0xFF3F7283;
        int pack = 0xFF6A4B2E;
        int skin = 0xFFD7A377;
        int cap = 0xFFC4612A;
        int dark = 0xFF1D1A17;

        // 地面影子
        // 椭圆软影子：压扁圆柱 + 半透明，随角色朝向
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, 0f, 0.03f, 0f);
        Matrix.scaleM(model, 0, 0.82f, 0.02f, 1.08f);
        Matrix.multiplyMM(composed, 0, parent, 0, model, 0);
        drawMeshA(cylinderVbo, cylinderCount, composed, 0x000000, 0.32f);

        float legFwd = stride * 0.22f;
        float armFwd = -legFwd * 0.78f;
        // 挥击时右臂向前甩出
        float rightArmFwd = -armFwd;
        if (engine.attackT > 0f) {
            float t = 1f - engine.attackT / 0.28f;
            rightArmFwd = -0.30f + (float) Math.sin(t * Math.PI) * 0.55f;
        }
        // 腿 + 靴（前后摆动）
        part(parent, -0.18f, 0.50f, legFwd, 0.24f, 0.90f, 0.28f, pants, 0, 0, 0, false);
        part(parent, -0.18f, 0.09f, legFwd - 0.06f, 0.27f, 0.17f, 0.38f, dark, 0, 0, 0, false);
        part(parent, 0.18f, 0.50f, -legFwd, 0.24f, 0.90f, 0.28f, pants, 0, 0, 0, false);
        part(parent, 0.18f, 0.09f, -legFwd - 0.06f, 0.27f, 0.17f, 0.38f, dark, 0, 0, 0, false);
        // 躯干
        part(parent, 0f, 1.27f, 0f, 0.64f, 0.66f, 0.36f, jacket, 0, 0, 0, false);
        // 背包（从追尾镜头能看到的棕色背包和顶卷）
        part(parent, 0f, 1.29f, 0.27f, 0.56f, 0.64f, 0.32f, pack, 0, 0, 0, false);
        part(parent, 0f, 1.64f, 0.27f, 0.46f, 0.16f, 0.28f, 0xFF4B3421, 0, 0, 0, false);
        part(parent, -0.23f, 1.28f, 0.29f, 0.08f, 0.64f, 0.34f, 0xFF2B2118, 0, 0, 0, false);
        part(parent, 0.23f, 1.28f, 0.29f, 0.08f, 0.64f, 0.34f, 0xFF2B2118, 0, 0, 0, false);
        // 手臂 + 手（与腿反向摆动）
        part(parent, -0.43f, 1.27f, armFwd, 0.17f, 0.62f, 0.22f, jacket, 0, 0, 0, false);
        part(parent, 0.43f, 1.27f, rightArmFwd, 0.17f, 0.62f, 0.22f, jacket, 0, 0, 0, false);
        part(parent, -0.43f, 0.93f, armFwd, 0.15f, 0.16f, 0.18f, skin, 0, 0, 0, false);
        part(parent, 0.43f, 0.93f, rightArmFwd, 0.15f, 0.16f, 0.18f, skin, 0, 0, 0, false);
        // 围脖
        part(parent, 0f, 1.62f, 0f, 0.38f, 0.10f, 0.32f, 0xFFD6C3A4, 0, 0, 0, false);
        // 头
        drawSphere(parent, 0f, 1.80f, 0f, 0.30f, 0.31f, 0.30f, skin);
        // 眼睛（两颗深色小珠）
        drawSphere(parent, -0.11f, 1.83f, -0.27f, 0.035f, 0.04f, 0.03f, 0xFF171210);
        drawSphere(parent, 0.11f, 1.83f, -0.27f, 0.035f, 0.04f, 0.03f, 0xFF171210);
        // 嘴巴
        part(parent, 0f, 1.71f, -0.285f, 0.12f, 0.028f, 0.02f, 0xFF8A3B2A, 0, 0, 0, false);
        // 贴合头部的毛线帽：球体帽 + 一圈翻边
        drawSphere(parent, 0f, 2.04f, 0f, 0.32f, 0.24f, 0.32f, cap);
        part(parent, 0f, 1.92f, 0f, 0.31f, 0.07f, 0.31f, 0xFF8F4520, 0, 0, 0, true);
    }

    private void drawZombie(float x, float z, float phase, float bob) {
        float swing = (float) Math.sin(phase * 7f + sceneTime) * 0.12f;
        int skin = 0xFF7A8F5B;
        int cloth = 0xFF4B5141;
        part(null, x, 1.02f, z, 0.54f, 0.74f, 0.34f, cloth, 0, 0, swing * 18f, false);
        drawSphere(null, x, 1.58f, z - 0.03f, 0.29f, 0.30f, 0.28f, skin);
        part(null, x - 0.19f, 1.02f, z - 0.34f, 0.16f, 0.66f, 0.16f, skin, -18f, 0, 0, false);
        part(null, x + 0.19f, 1.02f, z - 0.34f, 0.16f, 0.66f, 0.16f, skin, -18f, 0, 0, false);
        part(null, x - 0.16f, 0.33f, z + swing, 0.17f, 0.65f, 0.18f, cloth, 0, 0, 0, false);
        part(null, x + 0.16f, 0.33f, z - swing, 0.17f, 0.65f, 0.18f, cloth, 0, 0, 0, false);
        part(null, x, 1.55f, z - 0.195f, 0.10f, 0.046f, 0.02f, 0xFFB33B2C, 0, 0, 0, false);
    }

    private void drawFirstPersonInterior() {
        // 车内元素随车身矩阵（含俯仰/颠簸），第一人称下相对镜头固定
        float speedNorm = Math.min(1f, engine.speed / 20f);
        float bounce = (float) (Math.sin(sceneTime * 16f) * 0.045f
                + Math.sin(sceneTime * 7.3f) * 0.028f) * speedNorm;
        Matrix.setIdentityM(parent, 0);
        Matrix.translateM(parent, 0, engine.carX, bounce, engine.carZ);
        Matrix.rotateM(parent, 0, engine.carYaw, 0f, 1f, 0f);
        Matrix.rotateM(parent, 0, carPitch, 1f, 0f, 0f);

        // 引擎盖（车头，延伸到前方，屏幕下方可见）
        part(parent, 0f, 1.08f, -1.70f, 1.90f, 0.09f, 1.45f, 0xFFA04A24, 0, 0, 0, false);
        part(parent, 0f, 1.04f, -2.30f, 1.95f, 0.06f, 0.22f, 0xFF8A3F1E, 0, 0, 0, false);
        // 挡风玻璃 A 柱（屏幕两侧）+ 上沿
        part(parent, -0.30f, 1.52f, -1.35f, 0.10f, 0.50f, 0.12f, 0xFF2A2420, 0, 0, 8f, false);
        part(parent, 0.30f, 1.52f, -1.35f, 0.10f, 0.50f, 0.12f, 0xFF2A2420, 0, 0, -8f, false);
        part(parent, 0f, 1.58f, -0.62f, 1.40f, 0.06f, 0.14f, 0xFF2A2420, 0, 0, 0, false);
        // 仪表盘台（引擎盖后端）
        part(parent, 0f, 1.12f, -1.15f, 1.60f, 0.12f, 0.42f, 0xFF1E1A17, 0, 0, 0, false);
        // 方向盘（真实比例：半径 0.19，离眼睛约 0.55，只在屏幕下缘露出一道弧）
        part(parent, -0.42f, 1.28f, -0.85f, 0.19f, 0.045f, 0.19f, 0xFF3A2E26, 24f, 0, 0, true);
        part(parent, -0.42f, 1.28f, -0.81f, 0.07f, 0.07f, 0.06f, 0xFF1D1A17, 0, 0, 0, false);
        part(parent, -0.42f, 1.28f, -0.85f, 0.17f, 0.035f, 0.035f, 0xFF1D1A17, 0, 0, 0, false);
        part(parent, -0.42f, 1.28f, -0.85f, 0.035f, 0.17f, 0.035f, 0xFF1D1A17, 0, 0, 0, false);
    }

    private void drawFirstPersonHands() {
        if (engine.attackT <= 0f) return;
        // 挥击时镜头下方出现拳头，沿角色朝向向前伸出
        float t = 1f - engine.attackT / 0.28f;
        float reach = (float) Math.sin(t * Math.PI) * 0.45f;
        float fwx = -((float) Math.sin(Math.toRadians(engine.footYaw)));
        float fwz = -((float) Math.cos(Math.toRadians(engine.footYaw)));
        float hx = engine.footX + fwx * (0.5f + reach);
        float hz = engine.footZ + fwz * (0.5f + reach);
        part(null, hx, 1.42f, hz, 0.16f, 0.16f, 0.18f, 0xFFD7A377, 0, 0, 0, false);
        part(null, hx, 1.32f, hz + fwz * 0.05f, 0.14f, 0.20f, 0.14f, 0xFF3F7283, 0, 0, 0, false);
    }

    private void drawCar() {
        float carX = engine.carX;
        float sp = engine.speed;
        float steer = engine.onFoot ? 0f
                : (engine.inputRight ? 1f : 0f) - (engine.inputLeft ? 1f : 0f);
        float move = Math.min(1f, sp / 24f);
        float speedNorm = Math.min(1f, sp / 20f);
        // 悬挂颠簸：多频叠加，随速度增强
        float bounce = (float) (Math.sin(sceneTime * 16f) * 0.045f
                + Math.sin(sceneTime * 7.3f) * 0.028f) * speedNorm;
        float roll = steer * 3.5f * move;
        Matrix.setIdentityM(parent, 0);
        Matrix.translateM(parent, 0, carX, bounce, engine.carZ);
        Matrix.rotateM(parent, 0, engine.carYaw, 0f, 1f, 0f);
        Matrix.rotateM(parent, 0, carPitch, 1f, 0f, 0f);
        Matrix.rotateM(parent, 0, roll, 0f, 0f, 1f);

        // 车轴/底盘
        part(parent, 0f, 0.56f, 0f, 2.2f, 0.34f, 4.2f, 0xFF1E1A17, 0, 0, 0, false);
        // 车身
        part(parent, 0f, 0.88f, -0.05f, 2.0f, 0.58f, 4.0f, 0xFFB9572A, 0, 0, 0, false);
        part(parent, 0f, 1.02f, -1.58f, 1.82f, 0.40f, 1.10f, 0xFFC96B32, 0, 0, 0, false);
        // 驾驶舱
        part(parent, 0f, 1.46f, 0.35f, 1.68f, 0.62f, 1.95f, 0xFF9F4B27, 0, 0, 0, false);
        part(parent, 0f, 1.80f, 0.38f, 1.56f, 0.15f, 1.78f, 0xFF6B3A22, 0, 0, 0, false);
        // 车窗
        part(parent, 0f, 1.59f, -0.65f, 1.38f, 0.36f, 0.05f, 0xFF10191D, 0, 0, 0, false);
        part(parent, 0f, 1.59f, 1.34f, 1.36f, 0.32f, 0.05f, 0xFF10191D, 0, 0, 0, false);
        part(parent, 0.85f, 1.59f, 0.35f, 0.05f, 0.32f, 1.30f, 0xFF10191D, 0, 0, 0, false);
        part(parent, -0.85f, 1.59f, 0.35f, 0.05f, 0.32f, 1.30f, 0xFF10191D, 0, 0, 0, false);
        // 保险杠、车灯
        part(parent, 0f, 0.58f, -2.08f, 2.20f, 0.24f, 0.22f, 0xFF292421, 0, 0, 0, false);
        part(parent, 0f, 0.58f, 2.08f, 2.20f, 0.24f, 0.22f, 0xFF292421, 0, 0, 0, false);
        part(parent, -0.66f, 0.86f, -2.04f, 0.34f, 0.24f, 0.10f, 0xFFFFDD88, 0, 0, 0, false);
        part(parent, 0.66f, 0.86f, -2.04f, 0.34f, 0.24f, 0.10f, 0xFFFFDD88, 0, 0, 0, false);
        part(parent, -0.70f, 0.86f, 2.04f, 0.30f, 0.20f, 0.10f, 0xFFB52C20, 0, 0, 0, false);
        part(parent, 0.70f, 0.86f, 2.04f, 0.30f, 0.20f, 0.10f, 0xFFB52C20, 0, 0, 0, false);
        // 车顶行李架和备用油桶
        part(parent, 0.62f, 1.98f, 0.35f, 0.10f, 0.14f, 1.80f, 0xFF221C18, 0, 0, 0, false);
        part(parent, -0.62f, 1.98f, 0.35f, 0.10f, 0.14f, 1.80f, 0xFF221C18, 0, 0, 0, false);
        part(parent, 0.06f, 2.08f, 0.34f, 0.34f, 0.32f, 0.34f, 0xFF7A3424, 0, 0, 0, true);
        part(parent, 0.06f, 2.36f, 0.34f, 0.30f, 0.10f, 0.40f, 0xFF2D231D, 0, 0, 0, false);
        // 四个轮子：随行驶滚动，前轮随转向偏转
        float wheelSpin = (float) Math.toDegrees(-engine.carZ / 0.48f);
        float frontSteer = steer * 18f * move;
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                float steerY = (sz < 0) ? frontSteer : 0f; // 车头在 -z，前轮转向
                drawWheel(sx * 0.96f, 0.48f, sz * 1.34f, wheelSpin, steerY);
            }
        }
    }

    private void drawWheel(float wx, float wy, float wz, float spin, float steerY) {
        // 轮胎基矩阵：T * Ry(转向) * Rx(滚动) * Rz(轴转到横向)
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, wx, wy, wz);
        Matrix.rotateM(model, 0, steerY, 0f, 1f, 0f);
        Matrix.rotateM(model, 0, spin, 1f, 0f, 0f);
        Matrix.rotateM(model, 0, 90f, 0f, 0f, 1f);
        Matrix.multiplyMM(wheelBase, 0, parent, 0, model, 0);

        // 轮胎外圈
        Matrix.setIdentityM(model, 0);
        Matrix.scaleM(model, 0, 0.48f, 0.28f, 0.48f);
        Matrix.multiplyMM(composed, 0, wheelBase, 0, model, 0);
        drawMesh(cylinderVbo, cylinderCount, composed, 0xFF0E0D0C);
        // 轮毂
        Matrix.setIdentityM(model, 0);
        Matrix.scaleM(model, 0, 0.22f, 0.18f, 0.22f);
        Matrix.multiplyMM(composed, 0, wheelBase, 0, model, 0);
        drawMesh(cylinderVbo, cylinderCount, composed, 0xFF726A5D);
        // 十字轮辐（随滚动旋转，看得出轮胎在滚）
        Matrix.setIdentityM(model, 0);
        Matrix.scaleM(model, 0, 0.40f, 0.05f, 0.05f);
        Matrix.multiplyMM(composed, 0, wheelBase, 0, model, 0);
        drawMesh(cubeVbo, cubeCount, composed, 0xFF8B8374);
        Matrix.setIdentityM(model, 0);
        Matrix.scaleM(model, 0, 0.05f, 0.05f, 0.40f);
        Matrix.multiplyMM(composed, 0, wheelBase, 0, model, 0);
        drawMesh(cubeVbo, cubeCount, composed, 0xFF8B8374);
    }

    // ---------------------------------------------------------------
    // 绘制原语
    // ---------------------------------------------------------------
    private void part(float[] par, float lx, float ly, float lz, float sx, float sy, float sz,
                      int color, float rotX, float rotY, float rotZ, boolean cylinder) {
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, lx, ly, lz);
        if (rotY != 0f) Matrix.rotateM(model, 0, rotY, 0f, 1f, 0f);
        if (rotX != 0f) Matrix.rotateM(model, 0, rotX, 1f, 0f, 0f);
        if (rotZ != 0f) Matrix.rotateM(model, 0, rotZ, 0f, 0f, 1f);
        Matrix.scaleM(model, 0, sx, sy, sz);
        float[] m = model;
        if (par != null) {
            Matrix.multiplyMM(composed, 0, par, 0, model, 0);
            m = composed;
        }
        drawMesh(cylinder ? cylinderVbo : cubeVbo, cylinder ? cylinderCount : cubeCount, m, color);
    }

    private void drawSphere(float[] par, float lx, float ly, float lz,
                            float sx, float sy, float sz, int color) {
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, lx, ly, lz);
        Matrix.scaleM(model, 0, sx, sy, sz);
        float[] m = model;
        if (par != null) {
            Matrix.multiplyMM(composed, 0, par, 0, model, 0);
            m = composed;
        }
        drawMesh(sphereVbo, sphereCount, m, color);
    }

    private void drawMesh(int vbo, int count, float[] m, int color) {
        drawMeshA(vbo, count, m, color, 1f);
    }

    private void drawMeshA(int vbo, int count, float[] m, int color, float alpha) {
        GLES20.glUniformMatrix4fv(hModel, 1, false, m, 0);
        GLES20.glUniform4f(hColor, ((color >> 16) & 255) / 255f, ((color >> 8) & 255) / 255f,
                (color & 255) / 255f, alpha);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        GLES20.glEnableVertexAttribArray(hPos);
        GLES20.glVertexAttribPointer(hPos, 3, GLES20.GL_FLOAT, false, 24, 0);
        GLES20.glEnableVertexAttribArray(hNormal);
        GLES20.glVertexAttribPointer(hNormal, 3, GLES20.GL_FLOAT, false, 24, 12);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count);
    }
}
