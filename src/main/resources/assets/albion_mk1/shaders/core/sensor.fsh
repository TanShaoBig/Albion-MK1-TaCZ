#version 150

// Albion's sensor model in the TaCZ aperture pass. The three textures are
// the untouched scene, the depth-tested living-entity mask, and world depth.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D SceneDepth;
uniform mat4 WorldInverse;
uniform vec4 Aperture; // center and half extents in screen UVs
uniform vec4 Tuning;   // contrast, grain, scanline, intensity
uniform vec4 Signal;   // seconds, camera pitch, depth available, mask available
uniform int Preset;
out vec4 fragColor;

float sensorHash(vec2 p) {
    vec3 v = fract(p.xyx * 0.1031);
    v += dot(v, v.yzx + 33.33);
    return fract((v.x + v.y) * v.z);
}

vec3 viewPoint(vec2 uv, float d) {
    vec4 p = WorldInverse * vec4(vec3(uv, d) * 2.0 - 1.0, 1.0);
    return p.xyz / max(p.w, 0.00001);
}

vec3 neighbour(vec2 uv) {
    return viewPoint(uv, texture(SceneDepth, uv).r);
}

// One-sided differences avoid joining the foreground to a distant block across an edge.
vec4 relief(vec2 uv, vec2 px) {
    if (Signal.z < 0.5) return vec4(16.0, 0.5, 0.35, 0.0);
    float d = texture(SceneDepth, uv).r;
    if (d >= 0.999985) return vec4(-1.0, 0.5, 0.35, 0.0);
    vec3 c = viewPoint(uv, d);
    vec3 r = neighbour(uv + vec2(px.x, 0.0));
    vec3 l = neighbour(uv - vec2(px.x, 0.0));
    vec3 u = neighbour(uv + vec2(0.0, px.y));
    vec3 b = neighbour(uv - vec2(0.0, px.y));
    float dist = length(c);
    vec4 grad = abs(vec4(length(r), length(l), length(u), length(b)) - dist);
    float edge = clamp(dot(grad, vec4(1.0)) / max(0.26, dist * 0.075), 0.0, 1.0);
    vec3 dx = grad.x < grad.y ? r - c : c - l;
    vec3 dy = grad.z < grad.w ? u - c : c - b;
    vec3 n = cross(dx, dy);
    float up = 0.5, grazing = 0.35;
    if (length(n) > 0.000001 && max(length(dx), length(dy)) < max(0.38, dist * 0.065)) {
        n = normalize(n);
        if (dot(n, c) > 0.0) n = -n;
        up = 0.5 + 0.5 * dot(n, vec3(0.0, cos(Signal.y), sin(Signal.y)));
        grazing = 1.0 - abs(dot(n, normalize(c)));
    }
    return vec4(dist, up, grazing, edge);
}

float heat(vec2 uv) {
    return Signal.w > 0.5 ? texture(Sampler1, clamp(uv, vec2(0.0), vec2(1.0))).r : 0.0;
}

float ring(vec2 uv, vec2 offset) {
    return 0.25 * (heat(uv + offset) + heat(uv - offset)
                 + heat(uv + vec2(offset.y, -offset.x)) + heat(uv - vec2(offset.y, -offset.x)));
}

void main() {
    vec2 px = 1.0 / vec2(textureSize(Sampler0, 0));
    vec2 screen = gl_FragCoord.xy * px;
    vec2 axis = (screen - Aperture.xy) / max(Aperture.zw, px);
    float r = length(axis);
    float warp = Preset == 8 ? 0.0 : 0.045 * r * r;
    vec2 uv = clamp(screen - axis * Aperture.zw * warp, px, vec2(1.0)-px);
    vec3 src = texture(Sampler0, uv).rgb;
    float luma = dot(src, vec3(0.2126, 0.7152, 0.0722));
    vec4 surface = relief(uv, px);
    bool sky = surface.x < 0.0;
    float dist = sky ? 110.0 : surface.x;
    float up = surface.y, grazing = surface.z, edge = surface.w;
    float cool = exp(-dist * 0.024);
    float target = heat(uv);
    vec4 around = vec4(heat(uv+vec2(px.x,0)), heat(uv-vec2(px.x,0)),
                       heat(uv+vec2(0,px.y)), heat(uv-vec2(0,px.y)));
    float coverage = dot(around, vec4(0.25));
    float halo = max(max(around.x,around.y), max(around.z,around.w)) * (1.0-target);
    vec2 pix = floor(gl_FragCoord.xy);
    float noise = (sensorHash(pix + floor(Signal.x * 24.0) * vec2(17.3,29.7)) - 0.5) * Tuning.y;
    float scan = Tuning.z * (0.5 + 0.5 * sin(pix.y * 1.5707963));
    vec3 color;

    if (Preset == 8) {
        // Windeye. Bright terrain and sky remain in the cold band. Only the
        // depth-tested mask can give a pixel the hot yellow/white palette.
        float albedo = sqrt(clamp(luma, 0.0, 1.0));
        float terrain = 0.07 + min(0.62,luma*1.02) + up*0.13 + grazing*0.08 + edge*0.18 + cool*0.11;
        terrain = clamp((terrain-0.43)*Tuning.x + 0.43 + noise*0.025,0.0,1.0);
        vec3 cold = mix(vec3(0.037,0.038,0.127), vec3(0.112,0.117,0.325), smoothstep(0.0,0.55,terrain));
        cold = mix(cold, vec3(0.365,0.223,0.59), smoothstep(0.47,1.0,terrain));
        if (sky) cold = mix(vec3(0.025,0.031,0.102),vec3(0.082,0.065,0.205),albedo);
        float rim = clamp((1.0-coverage)*1.5 + grazing*0.32,0.0,1.0);
        float core = clamp(0.52 + albedo*0.57 - rim*0.76,0.0,1.0);
        vec3 hot = mix(vec3(1.0,0.55,0.045),vec3(1.0,0.915,0.18),smoothstep(0.0,0.48,core));
        hot = mix(hot,vec3(1.0,1.0,0.886),smoothstep(0.43,1.0,core));
        if (target < 0.999 && Signal.w > 0.5) {
            float size = clamp(1.0/(1080.0*px.y),0.6,2.0);
            vec2 a = floor(vec2(2,1)*size+0.5);
            vec2 b = floor(vec2(4,3)*size+0.5);
            float glow = coverage*0.20 + (ring(uv,px*a)+ring(uv,px*a.yx))*0.17
                       + (ring(uv,px*b)+ring(uv,px*b.yx))*0.11 + ring(uv,px*vec2(floor(6.0*size+0.5),0))*0.08;
            cold += (1.0-cold) * vec3(0.78,0.48,0.115) * glow;
        }
        color = mix(cold, hot, target) * (1.0 - 0.025*scan);
    } else if (Preset == 5) {
        float lifted = pow(max(luma,0.0025),0.40);
        float fill = sky ? 0.04 : (0.18+0.24*up+0.16*grazing+0.15*edge)*(0.35+0.65*cool);
        float tube = max(lifted*0.92,fill*0.78) + lifted*fill*0.36;
        tube = mix(tube, max(tube*1.24+0.18,0.62+0.24*(1.0-grazing)), target*0.82)*Tuning.x;
        float gated = (tube*1.42)/(0.62+tube);
        float grid = 1.0 - 0.042*Tuning.z*(0.5+0.5*sin(pix.y*2.09439+mod(pix.x,2.0)*1.57079));
        gated = clamp(gated*grid + noise*0.065*(1.0-gated*0.55),0.0,1.08);
        color = mix(vec3(0.006,0.032,0.010),vec3(0.095,0.680,0.180),smoothstep(0.0,0.58,gated));
        color = mix(color,vec3(0.680,1.0,0.720),smoothstep(0.48,1.05,gated));
        color *= 1.0-0.34*smoothstep(0.68,1.05,r);
    } else {
        float warm = max(0.0,src.r-src.b*0.85);
        float fire = sky ? 0.0 : smoothstep(0.44,0.90,luma*0.82+warm*0.78);
        float terrain = 0.10+0.14*up+0.11*grazing+0.12*edge+pow(max(luma,0.004),0.58)*0.28;
        float env = sky ? 0.035+luma*0.06 : clamp(terrain*(0.58+0.42*cool)+fire*0.68,0.05,0.96);
        float bio = clamp(0.76+0.20*(1.0-grazing*0.72)+0.09*luma-dist*0.0018,0.66,1.0);
        float t = clamp((mix(env,bio,target)-0.30)*Tuning.x+0.30+noise*0.032,0.0,1.0);
        if (Preset == 2) {
            float v = smoothstep(0.02,0.98,t);
            v = mix(v*0.86,pow(v,0.78),target);
            v = clamp(v-halo*0.14+edge*0.06*(1.0-target),0.0,1.0);
            color = mix(vec3(0.035,0.042,0.052),vec3(0.96,0.98,1.0),v)*(1.0-0.05*scan);
        } else {
            float v = 1.0-smoothstep(0.03,0.96,t+target*0.10);
            v = clamp(v*(1.0-edge*0.22*(1.0-target)),0.025,0.93);
            color = mix(vec3(0.028,0.030,0.038),vec3(0.86,0.89,0.92),v);
            float outline = min(1.0,dot(abs(around-target),vec4(1.15)));
            color = mix(color,vec3(0.78,0.42,0.14),outline*0.28);
            color *= (1.0-0.55*smoothstep(0.76,1.04,r))*(1.0-0.045*scan);
        }
    }
    fragColor = vec4(clamp(mix(src,color,Tuning.w),0.0,1.0),1.0);
}
