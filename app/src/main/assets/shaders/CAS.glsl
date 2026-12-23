// AetherPlayer — Contrast Adaptive Sharpening (CAS) GLSL hook for mpv / libplacebo
//!HOOK MAIN
//!BIND HOOKED
//!DESC Contrast Adaptive Sharpening (CAS)

#define SHARPNESS 0.45

vec4 hook() {
    vec2 pt = HOOKED_pt;
    vec3 a = HOOKED_texOff(vec2(-1.0, -1.0)).rgb;
    vec3 b = HOOKED_texOff(vec2( 0.0, -1.0)).rgb;
    vec3 c = HOOKED_texOff(vec2( 1.0, -1.0)).rgb;
    vec3 d = HOOKED_texOff(vec2(-1.0,  0.0)).rgb;
    vec3 e = HOOKED_texOff(vec2( 0.0,  0.0)).rgb;
    vec3 f = HOOKED_texOff(vec2( 1.0,  0.0)).rgb;
    vec3 g = HOOKED_texOff(vec2(-1.0,  1.0)).rgb;
    vec3 h = HOOKED_texOff(vec2( 0.0,  1.0)).rgb;
    vec3 i = HOOKED_texOff(vec2( 1.0,  1.0)).rgb;

    vec3 minRGB = min(min(min(d, e), min(f, b)), h);
    vec3 minRGB2 = min(min(min(minRGB, a), min(c, g)), i);
    minRGB += minRGB2;

    vec3 maxRGB = max(max(max(d, e), max(f, b)), h);
    vec3 maxRGB2 = max(max(max(maxRGB, a), max(c, g)), i);
    maxRGB += maxRGB2;

    vec3 rcpM = 1.0 / max(maxRGB, vec3(1e-5));
    vec3 amp = clamp(min(minRGB, 2.0 - maxRGB) * rcpM, 0.0, 1.0);
    amp = sqrt(amp);

    float peak = -1.0 / mix(8.0, 5.0, SHARPNESS);
    vec3 w = amp * peak;
    vec3 rcpWeight = 1.0 / (1.0 + 4.0 * w);

    vec3 outColor = clamp((b * w + d * w + f * w + h * w + e) * rcpWeight, 0.0, 1.0);
    return vec4(outColor, HOOKED_tex(HOOKED_pos).a);
}
