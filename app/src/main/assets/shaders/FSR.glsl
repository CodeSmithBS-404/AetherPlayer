// AetherPlayer — FidelityFX Super Resolution inspired Edge-Adaptive Spatial Upscale (RCAS)
//!HOOK MAIN
//!BIND HOOKED
//!DESC FSR Spatial Super-Resolution

#define FSR_SHARPNESS 0.65

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

vec4 hook() {
    vec3 n = HOOKED_texOff(vec2( 0.0, -1.0)).rgb;
    vec3 s = HOOKED_texOff(vec2( 0.0,  1.0)).rgb;
    vec3 w = HOOKED_texOff(vec2(-1.0,  0.0)).rgb;
    vec3 e = HOOKED_texOff(vec2( 1.0,  0.0)).rgb;
    vec3 c = HOOKED_texOff(vec2( 0.0,  0.0)).rgb;

    float ln = luma(n);
    float ls = luma(s);
    float lw = luma(w);
    float le = luma(e);
    float lc = luma(c);

    float mn = min(min(min(ln, ls), min(lw, le)), lc);
    float mx = max(max(max(ln, ls), max(lw, le)), lc);

    // Local edge direction weight to preserve diagonal edges without aliasing
    float dx = abs(lw - le);
    float dy = abs(ln - ls);
    float weightH = 1.0 / (1.0 + 4.0 * dx);
    float weightV = 1.0 / (1.0 + 4.0 * dy);
    vec3 blur = (w * weightH + e * weightH + n * weightV + s * weightV) / (2.0 * (weightH + weightV));

    float contrast = clamp(1.0 - (mx - mn) * 1.4, 0.25, 1.0);
    float lobe = mix(0.18, 0.62, FSR_SHARPNESS) * contrast;
    vec3 sharp = c + (c - blur) * lobe;

    vec3 lo = min(min(min(n, s), min(w, e)), c);
    vec3 hi = max(max(max(n, s), max(w, e)), c);
    return vec4(clamp(sharp, lo, hi), HOOKED_tex(HOOKED_pos).a);
}
