package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodsmog.agsl 生成，不要手改。 */
final class AgslBloodsmog {
    private AgslBloodsmog() {
    }

    static final String SRC = """
uniform shader uTex;
uniform float uT;
uniform float uAlpha;
uniform float uBreath;
uniform float uFall;
uniform float uSide;
uniform float uOut;
uniform float2 uSrc;
uniform float2 uDim;
uniform shader uHash;
half vn(float2 p) {
float2 i = floor(p);
float2 f = fract(p);
f = f * f * (3.0 - 2.0 * f);
return uHash.eval(i + f + 0.5).r;
}
void tap(float2 fc, float len, float pull, float t, half wa, half wn, inout half acc, inout half near) {
float2 q = float2(fc.x + (pull + uSide * t) * t, fc.y - len * t);
if (q.y < 0.0 || q.x < 0.0 || q.x > uDim.x || q.y > uDim.y - 4.0) return;
half s = uTex.eval(clamp(q, float2(2.0), uDim - 3.0) * 0.5).b * 2.0 - 1.0;
half e = smoothstep(half(-0.42), half(0.04), s) * (1.0 - smoothstep(half(0.20), half(0.52), s));
acc += e * wa;
near += e * wn;
}
half4 main(float2 fc) {
half n1 = vn(float2(fc.x * 0.0080, fc.y * 0.0052 - uT * 1.25) + 2.0);
half n2 = vn(float2(fc.x * 0.0200 + float(n1) * 1.7, fc.y * 0.0115 - uT * 2.3));
float2 curl = float2(float(n1), float(n2)) - 0.5;
float len = uFall * (0.72 + 0.56 * float(n2));
half acc = 0.0;
half near = 0.0;
float pull = curl.x * 230.0 + curl.y * 90.0 - (fc.x - uSrc.x) * 0.10;
tap(fc, len, pull, 0.050000, half(0.9259), half(0.8145), acc, near);
tap(fc, len, pull, 0.192857, half(0.7253), half(0.4244), acc, near);
tap(fc, len, pull, 0.335714, half(0.5414), half(0.1947), acc, near);
tap(fc, len, pull, 0.478571, half(0.3766), half(0.0739), acc, near);
tap(fc, len, pull, 0.621429, half(0.2330), half(0.0205), acc, near);
tap(fc, len, pull, 0.764286, half(0.1144), half(0.0031), acc, near);
tap(fc, len, pull, 0.907143, half(0.0283), half(0.0001), acc, near);
acc *= 0.5851;
near *= 0.7837;
if (acc < 0.01) return half4(0.0);
half n3 = vn(float2(fc.x * 0.046 + float(n2) * 2.6, fc.y * 0.021 - uT * 3.7));
half f = n1 * 0.22 + n2 * 0.43 + n3 * 0.35;
half wisp = 1.0 - abs(n2 * 2.0 - 1.0);
half torn = mix(half(0.60), half(0.22), min(near * 1.4, half(1.0)));
half d = acc * smoothstep(torn - 0.20, torn + 0.24, f) * (0.72 + 0.55 * wisp * wisp);
d *= half(mix(0.62, 1.12, uBreath));
if (uOut > 0.001) {
float r = length((fc - uSrc) / 540.0);
d *= half(1.0 - smoothstep(1.05 - uOut * 1.2, 1.35 - uOut * 1.2, r));
}
half a = clamp(d, half(0.0), half(0.80)) * half(uAlpha);
if (a < 0.006) return half4(0.0);
half glow = min(near * (0.55 + 0.9 * n3), half(1.0));
half3 col = mix(half3(0.085, 0.004, 0.018), half3(0.36, 0.010, 0.050), smoothstep(half(0.30), half(0.70), f));
col = mix(col, half3(0.86, 0.045, 0.115), glow * glow * 0.90);
return half4(col * a, a);
}
""";
}
