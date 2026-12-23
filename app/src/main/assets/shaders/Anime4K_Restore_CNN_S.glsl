// AetherPlayer — Lightweight Anime4K Restore (line-art clean & de-ring) hook
//!HOOK LUMA
//!BIND HOOKED
//!DESC Anime4K Restore S (Line-Art Clean)

vec4 hook() {
    float c = HOOKED_texOff(vec2( 0.0,  0.0)).x;
    float n = HOOKED_texOff(vec2( 0.0, -1.0)).x;
    float s = HOOKED_texOff(vec2( 0.0,  1.0)).x;
    float w = HOOKED_texOff(vec2(-1.0,  0.0)).x;
    float e = HOOKED_texOff(vec2( 1.0,  0.0)).x;
    float nw = HOOKED_texOff(vec2(-1.0, -1.0)).x;
    float ne = HOOKED_texOff(vec2( 1.0, -1.0)).x;
    float sw = HOOKED_texOff(vec2(-1.0,  1.0)).x;
    float se = HOOKED_texOff(vec2( 1.0,  1.0)).x;

    // Sobel gradient magnitude identifies crisp anime line art vs flat cel shading
    float gx = -nw - 2.0 * w - sw + ne + 2.0 * e + se;
    float gy = -nw - 2.0 * n - ne + sw + 2.0 * s + se;
    float grad = clamp(sqrt(gx * gx + gy * gy), 0.0, 1.0);

    float avg = (n + s + w + e) * 0.25;
    float hi = max(max(max(n, s), max(w, e)), c);
    float lo = min(min(min(n, s), min(w, e)), c);

    // Subtle dark-line thinning & flat-region de-noising
    float restored = mix(avg, c + (c - avg) * 0.72, smoothstep(0.06, 0.35, grad));
    return vec4(clamp(restored, lo, hi), 0.0, 0.0, 1.0);
}
