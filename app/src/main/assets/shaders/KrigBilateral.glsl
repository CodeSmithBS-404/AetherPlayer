// AetherPlayer — Lightweight Bilateral Chroma Restoration Hook (KrigBilateral-inspired)
// Aligns 4:2:0 chroma edges sharply to the decoded luma structure without color bleeding.
//!HOOK CHROMA
//!BIND HOOKED
//!BIND LUMA
//!DESC KrigBilateral Chroma Restoration
//!WIDTH LUMA.w
//!HEIGHT LUMA.h

vec4 hook() {
    vec2 pos = HOOKED_pos;
    float lumaCenter = LUMA_tex(pos).x;
    vec2 cCenter = HOOKED_tex(pos).xy;

    vec2 step = HOOKED_pt;
    vec2 sum = cCenter * 0.45;
    float wSum = 0.45;

    const float sigmaColor = 0.085;
    vec2 offsets[4] = vec2[4](
        vec2( step.x, 0.0),
        vec2(-step.x, 0.0),
        vec2(0.0,  step.y),
        vec2(0.0, -step.y)
    );

    for (int i = 0; i < 4; i++) {
        vec2 p = pos + offsets[i] * 0.75;
        float l = LUMA_tex(p).x;
        float diff = l - lumaCenter;
        float w = exp(-(diff * diff) / (2.0 * sigmaColor * sigmaColor)) * 0.25;
        sum += HOOKED_tex(p).xy * w;
        wSum += w;
    }

    vec2 restored = sum / max(wSum, 1e-4);
    return vec4(restored, 0.0, 1.0);
}
