package com.example.game.gl

import android.opengl.GLES30
import android.util.Log

/**
 * Compiles and links GLSL ES 3.00 shader programs tailored for a rich coastal sunset:
 * - Procedural sky dome with Rayleigh glow, sun disc, and drifting lit clouds
 * - Wet reflective asphalt with puddle Fresnel sun reflections, lane lines, curbs, and brake glow
 * - Animated ocean with multi-wave specular sun glitter path
 * - Clearcoat metallic PBR-inspired shader for bikes, riders, and glowing coastal city architecture
 * - Emissive / additive shader for exhaust flames, tire smoke, checkpoints, and light halos
 */
class ShaderProgram(vertexSrc: String, fragmentSrc: String, name: String) {
    val id: Int

    init {
        val vs = compile(GLES30.GL_VERTEX_SHADER, vertexSrc, "$name.VS")
        val fs = compile(GLES30.GL_FRAGMENT_SHADER, fragmentSrc, "$name.FS")
        id = GLES30.glCreateProgram()
        GLES30.glAttachShader(id, vs)
        GLES30.glAttachShader(id, fs)
        GLES30.glLinkProgram(id)

        val status = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("SunsetMotoGL", "Program link failed [$name]: ${GLES30.glGetProgramInfoLog(id)}")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
    }

    fun use() = GLES30.glUseProgram(id)
    fun loc(name: String): Int = GLES30.glGetUniformLocation(id, name)

    fun release() {
        GLES30.glDeleteProgram(id)
    }

    companion object {
        private fun compile(type: Int, src: String, label: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src)
            GLES30.glCompileShader(s)
            val status = IntArray(1)
            GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                Log.e("SunsetMotoGL", "Shader compile failed [$label]: ${GLES30.glGetShaderInfoLog(s)}")
            }
            return s
        }
    }
}

object Shaders {
    // Low/West sunset sun direction pointing toward the blazing ocean horizon!
    val SUN_DIR = floatArrayOf(-0.88f, 0.19f, -0.43f)

    // =========================================================================
    // 1. GOLDEN-HOUR SUNSET SKY DOME
    // =========================================================================
    const val SKY_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
uniform mat4 uViewProj;
out vec3 vDir;
void main() {
    vDir = aPos;
    vec4 pos = uViewProj * vec4(aPos, 1.0);
    gl_Position = pos.xyww;
}
"""

    const val SKY_FS = """#version 300 es
precision mediump float;
in vec3 vDir;
uniform vec3 uSunDir;
uniform float uTime;
out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p *= 2.05;
        a *= 0.48;
    }
    return v;
}

void main() {
    vec3 dir = normalize(vDir);
    float h = clamp(dir.y, -0.15, 1.0);

    vec3 zenith = vec3(0.07, 0.10, 0.28);
    vec3 midSky = vec3(0.32, 0.19, 0.42);
    vec3 horizon = vec3(0.98, 0.46, 0.24);
    vec3 lowerGlow = vec3(1.00, 0.68, 0.30);

    vec3 col = mix(horizon, midSky, smoothstep(0.0, 0.34, max(h, 0.0)));
    col = mix(col, zenith, smoothstep(0.24, 0.90, max(h, 0.0)));

    float sunDot = max(dot(dir, normalize(uSunDir)), 0.0);
    // Warm golden scattering glow near sunset azimuth
    col += lowerGlow * pow(sunDot, 3.0) * 0.55 * smoothstep(-0.1, 0.45, h);
    col += vec3(1.0, 0.85, 0.52) * pow(sunDot, 16.0) * 0.72;
    // Crisp glowing solar disc
    float disc = smoothstep(0.9965, 0.9988, sunDot);
    col = mix(col, vec3(1.35, 1.08, 0.75), disc);

    // Subtle sunlit drifting clouds
    if (dir.y > 0.03) {
        vec2 uv = dir.xz / (dir.y + 0.18) * 1.45;
        uv.x += uTime * 0.012;
        float c = fbm(uv);
        float cloudMask = smoothstep(0.46, 0.78, c) * smoothstep(0.03, 0.22, dir.y);
        vec3 cloudLit = mix(vec3(0.30, 0.20, 0.38), vec3(1.10, 0.58, 0.32), pow(sunDot, 1.5) * 0.85 + 0.15) * (0.65 + 0.55 * c);
        col = mix(col, cloudLit, cloudMask * 0.58);
    }

    // Subtle horizon warmth below sea plane
    if (dir.y < 0.0) {
        col = mix(col, vec3(0.18, 0.13, 0.26), smoothstep(0.0, -0.18, dir.y));
    }

    // STEP 12: ACES filmic grade so the sun disc rolls off like film
    col = clamp((col * 1.12 * (2.51 * col * 1.12 + 0.03)) / (col * 1.12 * (2.43 * col * 1.12 + 0.59) + 0.14), 0.0, 1.0);
    fragColor = vec4(col, 1.0);
}
"""

    // =========================================================================
    // 2. WET REFLECTIVE COASTAL ASPHALT ROAD SHADER
    // =========================================================================
    const val ROAD_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec4 aColor;
layout(location = 3) in vec2 aUV;

uniform mat4 uViewProj;
out vec3 vWorldPos;
out vec3 vNormal;
out vec4 vColor;
out vec2 vUV;

void main() {
    vWorldPos = aPos;
    vNormal = aNormal;
    vColor = aColor;
    vUV = aUV;
    gl_Position = uViewProj * vec4(aPos, 1.0);
}
"""

    const val ROAD_FS = """#version 300 es
precision mediump float;
in vec3 vWorldPos;
in vec3 vNormal;
in vec4 vColor;   // aColor.a = 1 start/finish, 0.55 tunnel, 0.30 circuit, 0 normal
in vec2 vUV;      // u = lateral [0..1] across road width, v = arcLength in meters

uniform vec3 uCamPos;
uniform vec3 uSunDir;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;
uniform float uQuality;     // 0 low, 1 medium, 2 high
uniform vec3 uPlayerPos;
uniform vec3 uPlayerFwd;
uniform float uPlayerBrake;
uniform sampler2D uAsphaltColor;
uniform sampler2D uAsphaltNormal;
uniform sampler2D uAsphaltRough;
uniform float uUseAsphaltTextures;
uniform sampler2D uShadowMap;
uniform mat4 uLightViewProj;
uniform float uShadowStrength;
uniform float uShadowTexel;

out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(234.34, 435.345));
    p += dot(p, p + 34.23);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p *= 2.07;
        a *= 0.5;
    }
    return v;
}

vec3 aces(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

vec3 perturbNormal(vec3 N, vec3 pos, vec2 uv, vec3 map) {
    vec3 q0 = dFdx(pos); vec3 q1 = dFdy(pos);
    vec2 st0 = dFdx(uv); vec2 st1 = dFdy(uv);
    vec3 S = normalize(q0 * st1.t - q1 * st0.t);
    vec3 T = normalize(-q0 * st1.s + q1 * st0.s);
    return normalize(mat3(S, T, N) * map);
}
float shadowFactor(vec3 pos, vec3 N, vec3 L) {
    if (uShadowStrength <= 0.001) return 1.0;
    vec4 lightPos = uLightViewProj * vec4(pos, 1.0);
    vec3 coords = lightPos.xyz / max(lightPos.w, 0.0001) * 0.5 + 0.5;
    if (coords.x < 0.0 || coords.x > 1.0 || coords.y < 0.0 || coords.y > 1.0 || coords.z > 1.0) return 1.0;
    float bias = max(0.0022 * (1.0 - max(dot(N, L), 0.0)), 0.00055);
    float shadow = 0.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            float depth = texture(uShadowMap, coords.xy + vec2(float(x), float(y)) * uShadowTexel).r;
            shadow += coords.z - bias > depth ? 1.0 : 0.0;
        }
    }
    return 1.0 - (shadow / 9.0) * uShadowStrength;
}

void main() {
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 L = normalize(uSunDir);
    float u = vUV.x;
    float v = vUV.y;
    vec2 wp = vec2(u * 17.0, mod(v, 128.0)); // local road meters, mediump-safe

    // STEP 1: real asphalt - multi-scale aggregate grain, stone speckle,
    // tar seams, repair patches and worn darker wheel tracks.
    float grain = fbm(wp * 2.6) * 0.55 + noise(wp * 14.0) * 0.30 + noise(wp * 46.0) * 0.15;
    float speckle = step(0.93, hash21(floor(wp * 38.0))) * 0.10
                  - step(hash21(floor(wp * 38.0) + 7.0), 0.06) * 0.05;
    vec3 col = mix(vec3(0.070, 0.072, 0.082), vec3(0.150, 0.148, 0.158), grain) + speckle;
    float patchMask = smoothstep(0.58, 0.66, fbm(wp * 0.16 + 3.1));
    col = mix(col, col * 0.72 + vec3(0.012, 0.010, 0.014), patchMask * 0.8);
    float seam = 1.0 - smoothstep(0.0, 0.045, abs(fract(v * 0.055) - 0.5) * 18.0 - 8.55);
    col *= 1.0 - seam * 0.35;

    vec2 asphaltUV = vec2(u * 2.35, v * 0.138);
    vec3 asphaltTex = texture(uAsphaltColor, asphaltUV).rgb;
    float asphaltRoughTex = texture(uAsphaltRough, asphaltUV).g;
    if (uUseAsphaltTextures > 0.5) {
        // Real CC0 PBR asphalt detail under the procedural wear/markings.
        col = mix(col, asphaltTex * vec3(0.42, 0.42, 0.46), 0.82);
    }

    // STEP 2: cracks cut into the surface (ridged noise) + normal perturbation
    float ridge = 1.0 - abs(2.0 * fbm(wp * 0.55 + 11.0) - 1.0);
    float crack = smoothstep(0.965, 0.995, ridge) * smoothstep(0.35, 0.6, fbm(wp * 0.08));
    col *= 1.0 - crack * 0.55;
    float e = 0.35;
    float hC = fbm(wp * 3.2);
    float hX = fbm((wp + vec2(e, 0.0)) * 3.2);
    float hZ = fbm((wp + vec2(0.0, e)) * 3.2);
    vec3 N = normalize(vNormal + vec3(hC - hX, 0.0, hC - hZ) * 0.55);
    if (uUseAsphaltTextures > 0.5) {
        vec3 nMap = texture(uAsphaltNormal, asphaltUV).rgb * 2.0 - 1.0;
        nMap.xy *= 0.72;
        N = perturbNormal(normalize(vNormal), vWorldPos, asphaltUV, normalize(nMap));
    }

    // STEP 3: wet/dry split by roughness mask - puddles are dark and mirror-like,
    // dry asphalt stays rough and matte.
    float puddleNoise = fbm(vec2(u * 4.6 + 1.3, v * 0.075));
    float wetness = smoothstep(0.60, 0.74, puddleNoise) * (0.55 + 0.45 * step(0.5, uQuality));
    float damp = smoothstep(0.38, 0.55, puddleNoise) * 0.5;
    float dryRoughness = mix(0.92, clamp(asphaltRoughTex, 0.35, 1.0), uUseAsphaltTextures);
    float roughness = mix(dryRoughness, 0.08, max(wetness, damp * 0.6));
    col *= mix(1.0, 0.55, wetness) * mix(1.0, 0.82, damp);

    float wear = exp(-pow((u - 0.32) * 7.0, 2.0)) + exp(-pow((u - 0.68) * 7.0, 2.0));
    col *= (1.0 - wear * 0.18);

    float isTunnel = step(0.45, vColor.a) * (1.0 - step(0.65, vColor.a));
    float isStart = step(0.85, vColor.a);
    float isCircuit = step(0.20, vColor.a) * (1.0 - step(0.40, vColor.a));

    // Worn painted markings: paint erodes with the same grain/cracks
    float paintWear = 0.72 + 0.28 * grain - crack * 0.5;
    float edgeLine = (smoothstep(0.048, 0.056, u) * (1.0 - smoothstep(0.068, 0.076, u))) +
                     (smoothstep(0.924, 0.932, u) * (1.0 - smoothstep(0.944, 0.952, u)));
    col = mix(col, vec3(0.82, 0.80, 0.75), edgeLine * 0.88 * paintWear);

    float centerMask = 1.0 - smoothstep(0.008, 0.015, abs(u - 0.5));
    float dash = step(0.42, fract(v * 0.09));
    vec3 centerColor = mix(vec3(0.88, 0.64, 0.22), vec3(0.88, 0.87, 0.83), isCircuit);
    col = mix(col, centerColor, centerMask * dash * (1.0 - isStart * 0.8) * paintWear);

    float curbBand = step(u, 0.044) + step(0.956, u);
    float curbStripe = step(0.5, fract(v * 0.28));
    vec3 curbCol = mix(vec3(0.72, 0.14, 0.13), vec3(0.85, 0.83, 0.79), curbStripe);
    col = mix(col, curbCol, clamp(curbBand, 0.0, 1.0) * mix(0.55, 0.92, isCircuit) * paintWear);

    if (isStart > 0.5) {
        float cx = floor(u * 14.0);
        float cy = floor(v * 1.45);
        float chk = mod(cx + cy, 2.0);
        float inside = step(0.07, u) * step(u, 0.93);
        col = mix(col, vec3(chk * 0.80 + 0.08), inside * 0.90 * paintWear);
    }

    // STEP 4 (road part): ambient occlusion toward the edges / under guardrails
    float edgeAO = smoothstep(0.0, 0.16, u) * smoothstep(1.0, 0.84, u);
    col *= mix(0.62, 1.0, edgeAO);

    // STEP 5: low sunset key light, soft wrap diffuse, cool sky fill
    float diff = max(dot(N, L), 0.0);
    float wrap = clamp((dot(N, L) + 0.45) / 1.45, 0.0, 1.0);
    float shadow = shadowFactor(vWorldPos, N, L) * (1.0 - isTunnel) + isTunnel;
    vec3 lit = col * (vec3(0.34, 0.32, 0.46) + vec3(1.18, 0.62, 0.34) * (diff * 0.75 + wrap * wrap * 0.35) * shadow);

    if (isTunnel > 0.5) {
        float pool = pow(0.5 + 0.5 * cos(v * 0.28), 3.0);
        lit *= 0.55;
        lit += col * vec3(1.15, 0.72, 0.30) * (0.45 + pool * 1.35);
    }

    // STEP 8: planar-style reflection - sky gradient + elongated sun streak on wet parts
    float ndotv = max(dot(N, V), 0.02);
    float fresnel = pow(1.0 - ndotv, 5.0) * 0.92 + 0.04;
    vec3 R = reflect(-V, N);
    vec3 skyRefl = mix(vec3(0.98, 0.48, 0.26), vec3(0.20, 0.20, 0.42), clamp(R.y * 2.2, 0.0, 1.0));
    float reflAmt = fresnel * mix(0.05, 0.42, wetness) * (1.0 - isTunnel * 0.7);
    lit = mix(lit, skyRefl, clamp(reflAmt, 0.0, 0.45));

    vec3 H = normalize(L + V);
    float specPower = mix(14.0, 240.0, 1.0 - roughness);
    float sunSpec = pow(max(dot(N, H), 0.0), specPower) * mix(0.10, 1.5, wetness) * (1.0 - isTunnel);
    lit += vec3(1.30, 0.72, 0.36) * sunSpec * shadow;

    if (uQuality > 0.2) {
        vec3 toRoad = vWorldPos - uPlayerPos;
        float distSq = dot(toRoad, toRoad);
        if (distSq < 1800.0) {
            float ahead = dot(toRoad, uPlayerFwd);
            float lateral = length(toRoad - uPlayerFwd * ahead);
            if (ahead > 0.5 && ahead < 36.0) {
                float beam = exp(-lateral * lateral * 0.095) * smoothstep(36.0, 4.0, ahead) * smoothstep(0.5, 2.5, ahead);
                lit += vec3(0.95, 0.88, 0.72) * beam * (0.30 + 0.45 * isTunnel + 0.35 * wetness);
            }
            if (ahead < -0.2 && ahead > -14.0 && uPlayerBrake > 0.05) {
                float tailGlow = exp(-lateral * lateral * 0.28) * smoothstep(-14.0, -1.0, ahead) * uPlayerBrake;
                lit += vec3(1.20, 0.14, 0.10) * tailGlow * (0.28 + 0.55 * wetness);
            }
        }
    }

    // STEP 9: height fog + warm sun in-scattering (fake volumetric glow toward sun)
    float dist = length(vWorldPos - uCamPos);
    float fog = clamp((dist - uFogStart) / max(uFogEnd - uFogStart, 1.0), 0.0, 1.0);
    fog = fog * fog * (1.0 - isTunnel * 0.65);
    vec3 viewDir = (vWorldPos - uCamPos) / max(dist, 0.001);
    float sunAmount = pow(max(dot(viewDir, L), 0.0), 6.0);
    vec3 fogCol = mix(uFogColor, vec3(1.05, 0.55, 0.28), sunAmount * 0.75);
    lit = mix(lit, fogCol, fog);

    // STEP 12: ACES filmic tone mapping + gentle cinematic grade
    lit = aces(lit * 1.12);
    lit = mix(lit, lit * vec3(1.04, 0.99, 0.94), 0.6);

    fragColor = vec4(lit, 1.0);
}
"""

    // =========================================================================
    // 3. ANIMATED SUNSET OCEAN SHADER
    // =========================================================================
    const val OCEAN_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
uniform mat4 uViewProj;
uniform float uTime;
out vec3 vWorldPos;
void main() {
    vec3 p = aPos;
    p.y += sin(p.x * 0.045 + uTime * 1.1) * 0.22 + cos(p.z * 0.055 + uTime * 0.85) * 0.18;
    vWorldPos = p;
    gl_Position = uViewProj * vec4(p, 1.0);
}
"""

    const val OCEAN_FS = """#version 300 es
precision mediump float;
in vec3 vWorldPos;
uniform vec3 uCamPos;
uniform vec3 uSunDir;
uniform vec3 uFogColor;
uniform float uTime;
uniform float uFogStart;
uniform float uFogEnd;
out vec4 fragColor;

void main() {
    vec2 p = vWorldPos.xz;
    // Layered wave normal perturbation
    float nx = sin(p.x * 0.09 + uTime * 1.4) * 0.14 + sin(p.x * 0.23 - p.y * 0.17 + uTime * 2.1) * 0.09;
    float nz = cos(p.y * 0.11 + uTime * 1.2) * 0.14 + cos(p.x * 0.16 + p.y * 0.21 - uTime * 1.9) * 0.09;
    vec3 N = normalize(vec3(nx, 1.0, nz));
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 L = normalize(uSunDir);

    float fresnel = pow(1.0 - max(dot(N, V), 0.02), 3.6);
    vec3 deepWater = vec3(0.03, 0.10, 0.22);
    vec3 skyReflect = mix(vec3(0.96, 0.44, 0.24), vec3(0.24, 0.18, 0.42), clamp(N.y * 0.5, 0.0, 1.0));
    vec3 col = mix(deepWater, skyReflect, fresnel * 0.85 + 0.12);

    // Blazing golden sun glitter trail across the ocean waves
    vec3 H = normalize(L + V);
    float glitter = pow(max(dot(N, H), 0.0), 64.0) * 1.65;
    float broadGlow = pow(max(dot(N, H), 0.0), 10.0) * 0.45;
    col += vec3(1.18, 0.72, 0.34) * (glitter + broadGlow);

    float dist = length(vWorldPos - uCamPos);
    float fog = clamp((dist - uFogStart) / max(uFogEnd - uFogStart, 1.0), 0.0, 1.0);
    col = mix(col, uFogColor, fog * fog);

    col = clamp((col * 1.12 * (2.51 * col * 1.12 + 0.03)) / (col * 1.12 * (2.43 * col * 1.12 + 0.59) + 0.14), 0.0, 1.0);
    fragColor = vec4(col, 0.94);
}
"""

    // =========================================================================
    // 4. PBR-INSPIRED CLEARCOAT LIT SOLID SHADER (Bikes, Riders, City, Props)
    // =========================================================================
    const val LIT_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec4 aColor;
layout(location = 3) in vec2 aUV;

uniform mat4 uModel;
uniform mat4 uViewProj;

out vec3 vWorldPos;
out vec3 vNormal;
out vec4 vColor;
out vec2 vUV;

void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    vWorldPos = wp.xyz;
    vNormal = mat3(uModel) * aNormal;
    vColor = aColor;
    vUV = aUV;
    gl_Position = uViewProj * wp;
}
"""

    const val LIT_FS = """#version 300 es
precision mediump float;
in vec3 vWorldPos;
in vec3 vNormal;
in vec4 vColor; // vColor.a: 1.0 standard, >1.5 emissive glow, 0.85 metallic clearcoat
in vec2 vUV;

uniform vec3 uCamPos;
uniform vec3 uSunDir;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;
uniform float uSpecStrength; // high for bikes/visors, low for terrain/buildings
uniform float uEmissiveBoost;
uniform vec3 uTint;
uniform float uUseTint;      // 1 = multiply vColor by uTint where vUV.x > 0.5
uniform float uTime;
uniform sampler2D uGroundColor;
uniform sampler2D uGroundNormal;
uniform sampler2D uGroundRough;
uniform float uUseGroundTextures;
uniform sampler2D uShadowMap;
uniform mat4 uLightViewProj;
uniform float uShadowStrength;
uniform float uShadowTexel;

out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(234.34, 435.345));
    p += dot(p, p + 34.23);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p *= 2.07;
        a *= 0.5;
    }
    return v;
}

vec3 perturbNormal(vec3 N, vec3 pos, vec2 uv, vec3 map) {
    vec3 q0 = dFdx(pos); vec3 q1 = dFdy(pos);
    vec2 st0 = dFdx(uv); vec2 st1 = dFdy(uv);
    vec3 S = normalize(q0 * st1.t - q1 * st0.t);
    vec3 T = normalize(-q0 * st1.s + q1 * st0.s);
    return normalize(mat3(S, T, N) * map);
}

vec3 aces(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

float shadowFactor(vec3 pos, vec3 N, vec3 L) {
    if (uShadowStrength <= 0.001) return 1.0;
    vec4 lightPos = uLightViewProj * vec4(pos, 1.0);
    vec3 coords = lightPos.xyz / max(lightPos.w, 0.0001) * 0.5 + 0.5;
    if (coords.x < 0.0 || coords.x > 1.0 || coords.y < 0.0 || coords.y > 1.0 || coords.z > 1.0) return 1.0;
    float bias = max(0.0022 * (1.0 - max(dot(N, L), 0.0)), 0.00055);
    float shadow = 0.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            float depth = texture(uShadowMap, coords.xy + vec2(float(x), float(y)) * uShadowTexel).r;
            shadow += coords.z - bias > depth ? 1.0 : 0.0;
        }
    }
    return 1.0 - (shadow / 9.0) * uShadowStrength;
}
vec3 applyFog(vec3 col, float dist, vec3 viewDir, vec3 L, float strength) {
    float fog = clamp((dist - uFogStart) / max(uFogEnd - uFogStart, 1.0), 0.0, 1.0);
    fog = fog * fog * strength;
    // STEP 9: warm in-scattering when looking toward the sunset (fake volumetrics)
    float sunAmount = pow(max(dot(viewDir, L), 0.0), 6.0);
    vec3 fogCol = mix(uFogColor, vec3(1.05, 0.55, 0.28), sunAmount * 0.75);
    return mix(col, fogCol, fog);
}

void main() {
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 L = normalize(uSunDir);
    float dist = length(vWorldPos - uCamPos);
    vec3 viewDir = (vWorldPos - uCamPos) / max(dist, 0.001);

    vec3 baseCol = vColor.rgb;
    if (uUseTint > 0.5 && vUV.x > 0.5) {
        baseCol = uTint;
    }

    // STEP 11: emissive surfaces pushed well above 1.0 so ACES rolls them off
    // like bloom (windows, lamps, head/brake lights, exhaust glow).
    if (vColor.a > 1.5) {
        vec3 glowCol = baseCol * (1.6 + uEmissiveBoost * 1.4);
        glowCol = applyFog(glowCol, dist, viewDir, L, 0.45);
        fragColor = vec4(aces(glowCol * 1.12), 1.0);
        return;
    }

    bool isGlossy = uSpecStrength > 0.5;
    vec3 N = normalize(vNormal);

    // STEP 1+2 for world surfaces: procedural material detail + normal-mapped
    // cracks/relief on terrain, rock, concrete and building walls.
    if (!isGlossy) {
        vec2 tp = vWorldPos.xz * 0.35 + vWorldPos.yy * 0.21;
        float detail = fbm(tp * 2.2) * 0.6 + noise(tp * 9.0) * 0.4;
        baseCol *= 0.88 + detail * 0.24;
        if (uUseGroundTextures > 0.5) {
            vec2 groundUV = vWorldPos.xz * 0.055;
            vec3 groundTex = texture(uGroundColor, groundUV).rgb;
            float groundDetail = dot(groundTex, vec3(0.3333));
            // Keep the authored terrain hue (grass/sand/rock) and borrow the
            // real CC0 texture's fine luminance + normal detail.
            baseCol *= mix(0.68, 1.42, groundDetail);
            vec3 gn = texture(uGroundNormal, groundUV).rgb * 2.0 - 1.0;
            gn.xy *= 0.55;
            N = perturbNormal(N, vWorldPos, groundUV, normalize(gn));
        }
        float ridge = 1.0 - abs(2.0 * fbm(tp * 0.9 + 5.0) - 1.0);
        float crack = smoothstep(0.96, 0.995, ridge) * clamp(N.y * 0.5 + 0.65, 0.15, 1.0);
        baseCol *= 1.0 - crack * 0.30;
        float e = 0.6;
        float hC = fbm(tp * 3.0);
        float hX = fbm(tp * 3.0 + vec2(e, 0.0));
        float hZ = fbm(tp * 3.0 + vec2(0.0, e));
        vec3 perturb = vec3(hC - hX, 0.0, hC - hZ) * 0.55;
        N = normalize(N + perturb * (1.0 - abs(N.y) * 0.55));
    }

    // STEP 4: ambient occlusion - undersides, ground contact and crevices darken
    float ao = 0.55 + 0.45 * clamp(N.y * 0.5 + 0.5, 0.0, 1.0);
    if (!isGlossy) {
        ao *= mix(0.55, 1.0, smoothstep(0.0, 6.0, vWorldPos.y));
    }

    // STEP 5: low sunset sun, wrap diffuse for soft terminator, hemisphere fill
    float diff = max(dot(N, L), 0.0);
    float wrap = clamp((dot(N, L) + 0.5) / 1.5, 0.0, 1.0);
    vec3 hemi = mix(vec3(0.24, 0.18, 0.26), vec3(0.40, 0.34, 0.58), N.y * 0.5 + 0.5);
    vec3 sunCol = vec3(1.22, 0.62, 0.32);
    float shadow = shadowFactor(vWorldPos, N, L);
    vec3 col = baseCol * ao * (hemi + sunCol * (diff * 0.80 + wrap * wrap * 0.38) * shadow);

    // STEP 7: clearcoat - tight top-coat lobe + broader paint lobe + fresnel
    // STEP 8: environment reflection of the sunset sky gradient on glossy paint
    vec3 H = normalize(L + V);
    float ndh = max(dot(N, H), 0.0);
    float clearcoat = pow(ndh, 180.0) * 1.35;
    float paintSpec = pow(ndh, mix(16.0, 64.0, clamp(uSpecStrength, 0.0, 1.0)));
    float fresnel = pow(1.0 - max(dot(N, V), 0.0), 5.0) * 0.92 + 0.04;
    vec3 R = reflect(-V, N);
    vec3 envRefl = mix(vec3(0.98, 0.48, 0.26), vec3(0.18, 0.20, 0.44), clamp(R.y * 1.8 + 0.25, 0.0, 1.0));
    float sunRefl = pow(max(dot(R, L), 0.0), 90.0);
    col += vec3(1.30, 0.78, 0.44) * (clearcoat + paintSpec * 0.55) * uSpecStrength * shadow;
    col += envRefl * fresnel * uSpecStrength * 0.55;
    col += vec3(1.35, 0.72, 0.38) * sunRefl * uSpecStrength * 0.9 * shadow;

    col += baseCol * uEmissiveBoost;

    col = applyFog(col, dist, viewDir, L, 1.0);

    // STEP 12: ACES filmic tone mapping + cinematic grade
    col = aces(col * 1.12);
    col = mix(col, col * vec3(1.04, 0.99, 0.94), 0.6);

    fragColor = vec4(col, 1.0);
}
"""

    // =========================================================================
    // 5. UNLIT / TRANSPARENT / ADDITIVE SHADER (Shadows, Flames, Smoke, Checkpoints)
    // =========================================================================
    const val FX_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec4 aColor;
layout(location = 3) in vec2 aUV;

uniform mat4 uModel;
uniform mat4 uViewProj;

out vec4 vColor;
out vec2 vUV;

void main() {
    vColor = aColor;
    vUV = aUV;
    gl_Position = uViewProj * (uModel * vec4(aPos, 1.0));
}
"""

    const val FX_FS = """#version 300 es
precision mediump float;
in vec4 vColor;
in vec2 vUV;
uniform vec4 uColor;
uniform float uSoftCircle; // 1 = radial soft falloff using vUV in [0..1]
out vec4 fragColor;

void main() {
    vec4 c = vColor * uColor;
    if (uSoftCircle > 0.5) {
        vec2 d = (vUV - vec2(0.5)) * 2.0;
        float r2 = dot(d, d);
        float alpha = clamp(1.0 - r2, 0.0, 1.0);
        c.a *= alpha * alpha;
    }
    if (c.a < 0.01) discard;
    fragColor = c;
}
"""
    // =========================================================================
    // 6. TEXTURED PBR SHADER FOR REAL GLB BIKE + RIDER MODELS
    // =========================================================================
    const val PBR_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 3) in vec2 aUV;
uniform mat4 uModel;
uniform mat4 uViewProj;
out vec3 vWorldPos;
out vec3 vNormal;
out vec2 vUV;
void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    vWorldPos = wp.xyz;
    vNormal = mat3(uModel) * aNormal;
    vUV = aUV;
    gl_Position = uViewProj * wp;
}
"""

    const val PBR_FS = """#version 300 es
precision highp float;
in vec3 vWorldPos;
in vec3 vNormal;
in vec2 vUV;
uniform sampler2D uBaseColor;
uniform sampler2D uOrm;       // R=AO, G=roughness, B=metallic (glTF convention)
uniform sampler2D uNormalMap;
uniform vec3 uCamPos;
uniform vec3 uSunDir;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;
uniform vec3 uTint;
uniform float uTintStrength;
uniform sampler2D uShadowMap;
uniform mat4 uLightViewProj;
uniform float uShadowStrength;
uniform float uShadowTexel;
out vec4 fragColor;

const float PI = 3.14159265359;
vec3 aces(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}
float distributionGGX(vec3 N, vec3 H, float roughness) {
    float a = roughness * roughness;
    float a2 = a * a;
    float ndh = max(dot(N, H), 0.0);
    float denom = ndh * ndh * (a2 - 1.0) + 1.0;
    return a2 / max(PI * denom * denom, 0.0001);
}
float geometrySchlickGGX(float ndv, float roughness) {
    float r = roughness + 1.0;
    float k = r * r / 8.0;
    return ndv / max(ndv * (1.0 - k) + k, 0.0001);
}
vec3 fresnelSchlick(float cosTheta, vec3 F0) {
    return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
}
vec3 perturbNormal(vec3 N, vec3 pos, vec2 uv, vec3 map) {
    vec3 q0 = dFdx(pos); vec3 q1 = dFdy(pos);
    vec2 st0 = dFdx(uv); vec2 st1 = dFdy(uv);
    vec3 S = normalize(q0 * st1.t - q1 * st0.t);
    vec3 T = normalize(-q0 * st1.s + q1 * st0.s);
    return normalize(mat3(S, T, N) * map);
}
float shadowFactor(vec3 pos, vec3 N, vec3 L) {
    if (uShadowStrength <= 0.001) return 1.0;
    vec4 lightPos = uLightViewProj * vec4(pos, 1.0);
    vec3 coords = lightPos.xyz / max(lightPos.w, 0.0001) * 0.5 + 0.5;
    if (coords.x < 0.0 || coords.x > 1.0 || coords.y < 0.0 || coords.y > 1.0 || coords.z > 1.0) return 1.0;
    float bias = max(0.0022 * (1.0 - max(dot(N, L), 0.0)), 0.00055);
    float shadow = 0.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            float depth = texture(uShadowMap, coords.xy + vec2(float(x), float(y)) * uShadowTexel).r;
            shadow += coords.z - bias > depth ? 1.0 : 0.0;
        }
    }
    return 1.0 - (shadow / 9.0) * uShadowStrength;
}
void main() {
    vec4 baseSample = texture(uBaseColor, vUV);
    vec3 albedo = baseSample.rgb;
    // Gentle livery tint: enough to tell rivals apart without repainting
    // tyres, engine and rider leathers a flat colour.
    float luminance = dot(albedo, vec3(0.2126, 0.7152, 0.0722));
    albedo = mix(albedo, albedo * (0.35 + uTint * 1.45), uTintStrength * smoothstep(0.08, 0.45, luminance));
    vec3 orm = texture(uOrm, vUV).rgb;
    float ao = clamp(orm.r, 0.15, 1.0);
    float roughness = clamp(orm.g, 0.05, 1.0);
    float metallic = clamp(orm.b, 0.0, 1.0);
    vec3 nMap = texture(uNormalMap, vUV).rgb * 2.0 - 1.0;
    vec3 N = perturbNormal(normalize(vNormal), vWorldPos, vUV, normalize(nMap));
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 L = normalize(uSunDir);
    vec3 H = normalize(L + V);
    float ndv = max(dot(N, V), 0.0);
    float ndl = max(dot(N, L), 0.0);
    vec3 F0 = mix(vec3(0.04), albedo, metallic);
    vec3 F = fresnelSchlick(max(dot(H, V), 0.0), F0);
    float D = distributionGGX(N, H, roughness);
    float G = geometrySchlickGGX(ndv, roughness) * geometrySchlickGGX(ndl, roughness);
    vec3 specular = D * G * F / max(4.0 * ndv * ndl, 0.001);
    vec3 kd = (vec3(1.0) - F) * (1.0 - metallic);
    vec3 sunColor = vec3(2.35, 1.18, 0.58);
    float shadow = shadowFactor(vWorldPos, N, L);
    vec3 direct = (kd * albedo / PI + specular) * sunColor * ndl * shadow;
    // Sunset image-based-lighting approximation: warm horizon, violet zenith,
    // dark ground bounce. This is what makes paint/glass/metal read as real.
    vec3 R = reflect(-V, N);
    vec3 env = mix(vec3(0.16, 0.10, 0.16), vec3(1.05, 0.48, 0.24), smoothstep(-0.35, 0.25, R.y));
    env = mix(env, vec3(0.16, 0.20, 0.48), smoothstep(0.25, 0.95, R.y));
    float sunReflection = pow(max(dot(R, L), 0.0), mix(18.0, 260.0, 1.0 - roughness));
    vec3 envF = fresnelSchlick(ndv, F0);
    vec3 ambient = (kd * albedo * vec3(0.30, 0.26, 0.42) + env * envF * (1.0 - roughness * 0.72)) * ao;
    vec3 col = direct + ambient + vec3(1.35, 0.72, 0.36) * sunReflection * (0.25 + metallic * 0.75) * shadow;
    float dist = length(vWorldPos - uCamPos);
    float fog = clamp((dist - uFogStart) / max(uFogEnd - uFogStart, 1.0), 0.0, 1.0);
    vec3 viewDir = (vWorldPos - uCamPos) / max(dist, 0.001);
    float sunAmount = pow(max(dot(viewDir, L), 0.0), 6.0);
    vec3 fogCol = mix(uFogColor, vec3(1.05, 0.55, 0.28), sunAmount * 0.75);
    col = mix(col, fogCol, fog * fog);
    col = aces(col * 1.10);
    col = mix(col, col * vec3(1.04, 0.99, 0.94), 0.55);
    fragColor = vec4(col, 1.0);
}
"""

    const val DEPTH_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
uniform mat4 uModel;
uniform mat4 uLightViewProj;
void main() { gl_Position = uLightViewProj * (uModel * vec4(aPos, 1.0)); }
"""
    const val DEPTH_FS = """#version 300 es
precision mediump float;
void main() {}
"""

}
