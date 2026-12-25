precision mediump float;
varying float glow;
#ifdef WARP
varying float streak;
varying vec2 axis;
#endif
void main(){
    vec2 v=gl_PointCoord-0.5;
#ifdef WARP
    v.y=-v.y;
    float d=length(vec2(dot(v,axis),dot(v,vec2(-axis.y,axis.x))*streak));
#else
    float d=length(v);
#endif
    float value=glow*(1.-smoothstep(.04,.47,d));
    gl_FragColor=vec4(vec3(value),1.);
}
