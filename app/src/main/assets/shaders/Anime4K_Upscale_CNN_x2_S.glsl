// AetherPlayer — Lightweight Anime4K x2 Edge-Directed Upscale hook
//!HOOK LUMA
//!BIND HOOKED
//!DESC Anime4K Upscale S x2
//!WHEN OUTPUT.w LUMA.w / 1.15 > OUTPUT.h LUMA.h / 1.15 > *
//!WIDTH LUMA.w 2 *
//!HEIGHT LUMA.h 2 *

vec4 hook() {
    float c = HOOKED_tex(HOOKED_pos).x;
    float n = HOOKED_texOff(vec2( 0.0, -0.5)).x;
    float s = HOOKED_texOff(vec2( 0.0,  0.5)).x;
    float w = HOOKED_texOff(vec2(-0.5,  0.0)).x;
    float e = HOOKED_texOff(vec2( 0.5,  0.0)).x;

    float minV = min(min(min(n, s), min(w, e)), c);
    float maxV = max(max(max(n, s), max(w, e)), c);
    float edge = maxV - minV;

    // Push edge transitions toward dark ink or bright fill for razor-sharp line art
    float mid = (minV + maxV) * 0.5;
    float snapped = mix(c, (c < mid) ? minV : maxV, smoothstep(0.08, 0.45, edge) * 0.45);
    return vec4(clamp(snapped, 0.0, 1.0), 0.0, 0.0, 1.0);
}
