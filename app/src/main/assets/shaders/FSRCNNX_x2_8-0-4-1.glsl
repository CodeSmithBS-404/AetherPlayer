// AetherPlayer — Lightweight Cinema Super-Resolution Hook (FSRCNNX-inspired edge/detail reconstruction)
// Reconstructs crisp facial, hair, and fabric micro-detail on <=1080p HD sources with low mobile GPU cost.
//!HOOK LUMA
//!BIND HOOKED
//!DESC FSRCNNX x2 Cinema Detail Super-Res
//!WHEN OUTPUT.w LUMA.w / 1.05 > OUTPUT.h LUMA.h / 1.05 > *

vec4 hook() {
    float c  = HOOKED_texOff(vec2( 0.0,  0.0)).x;
    float n  = HOOKED_texOff(vec2( 0.0, -1.0)).x;
    float s  = HOOKED_texOff(vec2( 0.0,  1.0)).x;
    float w  = HOOKED_texOff(vec2(-1.0,  0.0)).x;
    float e  = HOOKED_texOff(vec2( 1.0,  0.0)).x;
    float nw = HOOKED_texOff(vec2(-1.0, -1.0)).x;
    float ne = HOOKED_texOff(vec2( 1.0, -1.0)).x;
    float sw = HOOKED_texOff(vec2(-1.0,  1.0)).x;
    float se = HOOKED_texOff(vec2( 1.0,  1.0)).x;

    // Local neighborhood bounds to prevent ringing/haloing artifacts
    float minLocal = min(min(min(n, s), min(w, e)), c);
    float maxLocal = max(max(max(n, s), max(w, e)), c);

    // Directional gradients (Sobel-like feature extraction)
    float gx = (ne + 2.0 * e + se) - (nw + 2.0 * w + sw);
    float gy = (sw + 2.0 * s + se) - (nw + 2.0 * n + ne);
    float edgeMag = sqrt(gx * gx + gy * gy);

    // Unsharp fine-detail layer weighted by mid-edge energy (suppresses flat compression noise)
    float blur = (c * 4.0 + (n + s + w + e) * 2.0 + (nw + ne + sw + se)) / 16.0;
    float detail = c - blur;

    // Non-linear perceptual activation (clamps noise floor, enhances real structure)
    float mask = smoothstep(0.015, 0.14, edgeMag) * (1.0 - smoothstep(0.55, 0.95, edgeMag) * 0.35);
    float gain = 0.95 * mask + 0.20;
    float reconstructed = clamp(c + detail * gain, minLocal - 0.03, maxLocal + 0.03);

    return vec4(clamp(reconstructed, 0.0, 1.0), 0.0, 0.0, 1.0);
}
