package fr.lulu.unison.ui.tap

import org.intellij.lang.annotations.Language

/**
 * « Le mélange ». Repère : uUnit pixels valent 1 (la largeur, sur un téléphone debout), q.y descend depuis le bord du haut, celui qui touche l'autre
 * téléphone ; l'onde part de là. T : secondes depuis le toc, négatif pendant l'approche. Les gouttes ([sp] : centre et
 * rayon) sont placées une fois par image par TapDrops, pas pour chaque pixel.
 */
@Language("AGSL")
internal const val TAP_AGSL = """
uniform float uWidth;
uniform float uUnit;
uniform float T;
uniform float uTime;
uniform float uN;
uniform float uL;
uniform float sd;
uniform float K;
uniform float film;
uniform float4 sp[12];
uniform shader uArt;

const float B = .03;
const float TILE = 128.;
const float3 ROSE = float3(1., .055, .27);
const float3 BLEU = float3(.04, .2, 1.);
const float3 PECHE = float3(1., .36, .12);
const float3 CIEL = float3(.03, .62, 1.);

float sat(float x) { return clamp(x, 0., 1.); }
float sg(float t, float a, float b) { return sat((t - a) / (b - a)); }
float io(float x) { x = sat(x); return x * x * x * (x * (x * 6. - 15.) + 10.); }
float h1(float2 p) { p = fract(p * float2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float box(float2 p, float2 b, float r) { p = abs(p) - b + r; return length(max(p, float2(0.))) + min(max(p.x, p.y), 0.) - r; }
float smn(float a, float b, float k) { float h = max(k - abs(a - b), 0.) / k; return min(a, b) - h * h * h * k / 6.; }
float3 own() { return sd < .5 ? ROSE : BLEU; }
float3 oth() { return sd < .5 ? BLEU : ROSE; }

// Huit pochettes par personne : les siennes en haut de la planche, celles de l'autre en bas.
float3 art(float id, float mine, float2 u) {
    u = clamp(u, float2(.01), float2(.99)); id = mod(id, 8.);
    float2 cell = float2(mod(id, 4.), floor(id / 4.) + (mine > .5 ? 0. : 2.));
    return pow(uArt.eval((cell + u) * TILE).rgb, half3(2.2));
}

float3 env(float3 r) {
    float3 c = mix(ROSE, BLEU, smoothstep(-.7, .7, r.y)) * .22;
    float s1 = smoothstep(.13, .06, abs(r.x + .52)) * smoothstep(.85, .55, abs(r.y));
    float s2 = smoothstep(.16, .1, length((r.xy - float2(.55, .5)) * float2(1., 1.4)));
    c += float3(1., .97, 1.) * (s1 * 3.6 + s2 * 5.);
    c += PECHE * 2.2 * smoothstep(.55, 1., -r.y) + CIEL * 2. * smoothstep(.55, 1., r.y);
    c += ROSE * 1.6 * smoothstep(.5, .95, r.x) * smoothstep(.4, -.4, r.y);
    return c;
}

float3 wall(float2 q, float who) {
    float2 g = q + float2(0., .1);
    g = float2(.98007 * g.x - .19867 * g.y, .19867 * g.x + .98007 * g.y) / .262;
    float col = floor(g.x);
    g.y += (mod(col, 2.) * 2. - 1.) * uTime * .10 + col * .37;
    float2 id = floor(g); float2 f = fract(g);
    float d = box(f - .5, float2(.465), .075);
    float n = floor(h1(id + who * 31.) * 8.);
    n = mod(id.x * 3. + id.y * (who < .5 ? 1. : 3.) + who * 2. + floor(n * .3), 8.);
    float3 a = art(n, abs(who - sd) < .5 ? 1. : 0., (f - .5) / .93 + .5);
    a = mix(a, (who < .5 ? ROSE : BLEU) * (dot(a, float3(.3, .5, .2)) * 1.5 + .03), .5);
    return a * smoothstep(.012, -.012, d) * (.85 + .3 * (1. - f.y));
}

float3 wave(float2 P, float2 q, float t) {
    float r = length(P); float2 dir = P / max(r, 1e-3); float dq = 0.;
    float fr = 2.15 * sg(t, 0., 1.75) * (1.35 - .35 * sg(t, 0., 1.75)); float am = 1. - sg(t, 1.3, 2.);
    for (int i = 0; i < 3; i++) {
        float n = float(i); float x = (r - fr + n * .25) / (.075 + .01 * n);
        dq += -x * exp(-x * x) * (1. - .32 * n) * step(0., fr - n * .25 + .1);
    }
    dq *= am;
    float2 s = sd < .5 ? float2(1., -1.) : float2(-1., 1.);
    float w = smoothstep(.03, -.03, r - fr);
    float3 c;
    c.r = mix(wall((P - dir * .105 * dq) * s, sd) * .6, wall((P - dir * .105 * dq) * s, 1. - sd), w).r;
    c.g = mix(wall((P - dir * .130 * dq) * s, sd) * .6, wall((P - dir * .130 * dq) * s, 1. - sd), w).g;
    c.b = mix(wall((P - dir * .155 * dq) * s, sd) * .6, wall((P - dir * .155 * dq) * s, 1. - sd), w).b;
    float spec = sat(dq * dot(dir, float2(-.53, .848)) * 1.6);
    c *= 1. + dq * .9; c += float3(1.) * spec * spec * 1.6;
    float e = (r - fr) / .02;
    c += mix(oth(), float3(1.), .6) * exp(-e * e) * am * 1.5;
    c *= mix(1., .05 + .75 * smoothstep(.85, .05, q.y), sg(t, 1.3, 2.2));
    return c * sg(t, 0., .3);
}

float map(float3 p) {
    float d = 1e3;
    for (int i = 0; i < 12; i++) if (sp[i].w > .002) d = smn(d, length(p - sp[i].xyz) - sp[i].w, K);
    if (film > 0.) d = smn(d, length(p.yz - float2(B - .012, 0.)) - .03 * film, .16);
    return d + .004 * sin(p.x * 15. + uTime * 2.3) * sin(p.y * 13. - uTime * 1.9);
}

float3 normal(float3 p) {
    float a = map(p + float3(.003, 0., 0.)) - map(p - float3(.003, 0., 0.));
    float b = map(p + float3(0., .003, 0.)) - map(p - float3(0., .003, 0.));
    float c = map(p + float3(0., 0., .003)) - map(p - float3(0., 0., .003));
    return normalize(float3(a, b, c));
}

// z touché, ou -9 ; y : au plus près des gouttes, pour leur halo.
float2 march(float2 P) {
    float md = 1e3;
    for (int i = 0; i < 12; i++) if (sp[i].w > .002) md = min(md, length(P - sp[i].xy) - sp[i].w);
    if (film > 0.) md = min(md, abs(P.y - B));
    if (md > .12) return float2(-9., md);
    float z = 0.;
    for (int i = 0; i < 26; i++) {
        float d = map(float3(P, .4 - z));
        md = min(md, d);
        if (d < .002) return float2(.4 - z, md);
        z += d * .94;
        if (z > .75) break;
    }
    return float2(-9., md);
}

float3 glass(float3 n, float3 a, float3 b, float3 bg, float m) {
    float fr = pow(1. - sat(n.z), 3.); float3 r = reflect(float3(0., 0., -1.), n);
    float3 c = bg * mix(float3(1.), a * 1.4 + .25, .6) + mix(a, b, sat(.5 + n.y * .6)) * (.10 + .8 * pow(sat(1. - n.z), 1.5) + m);
    c += env(r) * (.10 + .75 * fr) + (.5 + .5 * cos(6.283 * (n.z * 1.6 + float3(0., .33, .67)))) * fr * .35;
    return c + float3(1.) * pow(sat(dot(r, float3(-.4467, .5956, .6452))), 70.) * 2.5;
}

float3 idle(float2 q) {
    float near = smoothstep(-1.1, 0., T); float k = 1. - sg(T, 0., .38);
    if (k <= 0.) return float3(0.);
    float2 r = q; r.y += (1. - k) * (1. - k) * .9 * (.4 + q.y);
    float2 v = r - float2(0., .6); float d = length(v); float br = .5 + .5 * sin(uTime * 2.2 + sd * 1.2);
    float3 a = own();
    float3 i = a * (.05 * exp(-d * 2.2) + (.16 + 1.1 * near * near) * exp(-q.y * mix(7., 3.2, near)) * (.75 + .25 * sin(q.x * 5. + uTime)));
    float R = .27 + .006 * br; float ring = abs(d - R);
    i += a * (.0042 / (ring + .0035)) * (.8 + .4 * br) * smoothstep(.34, 0., ring);
    i += float3(.8) * smoothstep(.006, 0., ring);
    float w = fract(uTime * .45 + sd * .3);
    i += a * .35 * smoothstep(.02, 0., abs(d - R - w * .35)) * (1. - w) * (1. - w);
    if (d < R - .035) i = mix(i, art(0., 1., v / (2. * (R - .035)) + .5) * .85, smoothstep(0., .005, R - .035 - d));
    return i * k;
}

float3 approach(float3 c, float2 q) {
    float g = smoothstep(-1.75, -.04, T); float pull = smoothstep(-.45, 0., T);
    if (g <= 0.) return c;
    float2 hit = march(q);
    float3 a = own();
    float3 around = c + a * .45 * g * exp(-max(hit.y, 0.) * 20.);
    if (hit.x <= -5.) return around;
    // Le bord se fond dans ce qui l'entoure : dessiné en petit puis agrandi, il ferait des escaliers.
    float3 n = normal(float3(q, hit.x));
    return mix(around, glass(n, a, sd < .5 ? PECHE : CIEL, c * .55, .12 + .25 * pull), smoothstep(0., .34, n.z));
}

float3 burst(float3 c, float2 P, float2 q, float t) {
    float2 hit = march(P);
    float3 around = c + mix(ROSE, BLEU, step(P.y, 0.)) * .4 * exp(-max(hit.y, 0.) * 24.) * (1. - sg(T, .6, 1.3));
    if (hit.x <= -5.) return around;
    float3 p = float3(P, hit.x); float3 n = normal(p);
    float wa = 0.; float wb = 0.;
    for (int i = 0; i < 12; i++) if (sp[i].w > .002) {
        float w = exp(-16. * (length(p - sp[i].xyz) - sp[i].w));
        if (i == 1 || (i > 1 && sp[i].y < 0.)) wb += w; else wa += w;
    }
    float m = smoothstep(.15, .85, wb / (wa + wb)); float mid = 4. * m * (1. - m);
    float2 z = P - n.xy * .11;
    float3 bg = wave(z, q + (z - P) * (sd < .5 ? float2(1., -1.) : float2(-1., 1.)), t);
    float3 drop = glass(n, mix(ROSE, BLEU, m), mix(PECHE, CIEL, m), min(bg, float3(.45)), .10 + .22 * exp(-T * 6.)) + float3(1., .6, .95) * mid * .14 * exp(-T * 3.);
    return mix(around, drop, smoothstep(0., .34, n.z));
}

float3 scene(float2 P, float2 q) {
    float t = max(T - .1, 0.);
    float3 c = wave(P, q, t) * mix(1., .13, io(sg(T, 1.25, 2.1)) * (1. - .85 * sg(T, uL, uL + .9)));
    if (T < 1.45) c = burst(c, P, q, t);
    float e = T - uL; float la = step(0., e); float gl = mix(uN * uN, .32 + .9 * exp(-e * 3.), la);
    c += mix(mix(oth(), own(), .25 * uN), float3(1., .8, 1.), .07 * gl) * gl * .6 * exp(-q.y * mix(7., 2.7, uN)) * sg(T, 2., 2.4);
    if (e > 0.) c += mix(oth(), float3(1.), .6) * exp(-abs(length(P) - e * 1.5) * 20.) * exp(-e * 3.) * 1.5;
    // Le texte se pose sur un fond assombri.
    float a = smoothstep(.15, .6, e);
    return c * (1. - .8 * smoothstep(.62, .95, q.y) * a) * (1. - .55 * smoothstep(.5, .75, q.y) * sg(T, 1.9, 2.4));
}

half4 main(float2 xy) {
    float2 q = float2((xy.x - uWidth * .5) / uUnit, xy.y / uUnit + B);
    float2 P = sd < .5 ? float2(q.x, -q.y) : float2(-q.x, q.y);
    float3 c = idle(q);
    if (T <= 0.) c = approach(c, q);
    else {
        c += scene(P, q) * sg(T, 0., .12);
        c += (own() * 1.5 * exp(-q.y * 3.6) + float3(1., .85, 1.) * 1.6 * exp(-q.y * 13.)) * exp(-T * 6.);
    }
    c = max(c, float3(0.)) * 1.05;
    c = clamp((c * (2.51 * c + .03)) / (c * (2.43 * c + .59) + .14), float3(0.), float3(1.));
    c = pow(c, float3(1. / 2.2));
    float g = fract(sin(dot(xy, float2(12.9898, 78.233)) + fract(uTime) * 7.) * 43758.5453);
    c += (g - .5) * .014 * step(.004, c.r + c.b);
    return half4(half3(clamp(c, float3(0.), float3(1.))), 1.);
}
"""
