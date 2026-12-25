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

    vec2 pxStep = HOOKED_pt * 0.75;
    vec2 sum = cCenter * 0.45;
    float wSum = 0.45;
    const float invTwoSigmaSq = 1.0 / (2.0 * 0.085 * 0.085);

    vec2 p0 = pos + vec2( pxStep.x, 0.0);
    float d0 = LUMA_tex(p0).x - lumaCenter;
    float w0 = exp(-(d0 * d0) * invTwoSigmaSq) * 0.25;
    sum += HOOKED_tex(p0).xy * w0;
    wSum += w0;

    vec2 p1 = pos + vec2(-pxStep.x, 0.0);
    float d1 = LUMA_tex(p1).x - lumaCenter;
    float w1 = exp(-(d1 * d1) * invTwoSigmaSq) * 0.25;
    sum += HOOKED_tex(p1).xy * w1;
    wSum += w1;

    vec2 p2 = pos + vec2(0.0,  pxStep.y);
    float d2 = LUMA_tex(p2).x - lumaCenter;
    float w2 = exp(-(d2 * d2) * invTwoSigmaSq) * 0.25;
    sum += HOOKED_tex(p2).xy * w2;
    wSum += w2;

    vec2 p3 = pos + vec2(0.0, -pxStep.y);
    float d3 = LUMA_tex(p3).x - lumaCenter;
    float w3 = exp(-(d3 * d3) * invTwoSigmaSq) * 0.25;
    sum += HOOKED_tex(p3).xy * w3;
    wSum += w3;

    vec2 restored = sum / max(wSum, 0.0001);
    return vec4(restored, 0.0, 1.0);
}
