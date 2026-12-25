precision mediump float;
uniform sampler2D stars;
uniform vec2 viewport;
uniform vec4 box;
uniform float radius;
varying vec2 local;
void main() {
    // Distance and inward refraction along the rounded glass edge.
    vec2 q = abs(local) - box.zw + radius;
    float depth = radius - length(max(q, 0.)) - min(max(q.x,q.y),0.);
    if (depth < 0.) discard;
    vec2 normal = sign(local) * normalize(max(q,vec2(.01)));
    float edge = 1. - smoothstep(0.,radius,depth);
    vec2 uv = (box.xy + local*.96 - normal*edge*radius*1.45) / viewport;
    vec2 blur = vec2(1.6) / viewport;
    vec3 light = texture2D(stars,uv).rgb * .4;
    light += (texture2D(stars,uv+blur).rgb + texture2D(stars,uv-blur).rgb
        + texture2D(stars,uv+vec2(blur.x,-blur.y)).rgb
        + texture2D(stars,uv+vec2(-blur.x,blur.y)).rgb) * .15;
    gl_FragColor = vec4(light*(1.3+edge*2.),1.);
}
