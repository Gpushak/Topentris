precision highp float;
attribute vec4 seed;
uniform vec4 clockData; // seconds, aspect, pixels per point, track seed
uniform vec4 shape; // previous, current, transition, density
uniform vec4 sound; // kick, bass, snare, hats
uniform vec4 lens; // camera, rotation, zoom, light
uniform vec4 eventData; // burst, warp, collapse, melody
uniform vec4 rotations; // cos/sin for XY, YZ
uniform vec3 rotationGain; // cos/sin for XZ, profile brightness
varying float glow;
#ifdef WARP
varying float streak;
varying vec2 axis;
#endif
const float tau=6.2831853;
// Avoid in-place swizzled matrix multiplication, miscompiled by SwiftShader.
vec2 turn(vec2 v,vec2 cs){
    return vec2(v.x*cs.x+v.y*cs.y,v.y*cs.x-v.x*cs.y);
}
vec3 pattern(float mode,float t,vec4 q){
    float u=q.x,v=q.y,w=q.z,h=q.w;
    float a=tau*u;
    float k=eventData.w;
    if(mode<0.5){
        float z=fract(v+t*.086);
        a+=z*3.4+t*.1;
        float wall=1.23+.15*sin(6.*a+z*12.+t)+.32*w*w+.09*k;
        return vec3(wall*vec2(cos(a),sin(a)),z*6.-2.85);
    }
    if(mode<1.5){
        float r=sqrt(v);
        a=floor(u*5.)*tau/5.+r*5.8+t*.21+(w-.5)*(.19+.8*h*h);
        return vec3(2.35*r*vec2(cos(a),sin(a)),(h-.5)*(.13+.4*(1.-r)));
    }
    if(mode<2.5){
        float x=4.8*(u-.5);
        return vec3(x,.79*sin(x*3.+t+v*3.)+.34*cos(5.*x-t+v*2.)+(w-.5)*.12,
                    (v-.5)*2.3+.24*sin(x*4.+t*.3));
    }
    if(mode<3.5){
        float b=v*tau;
        float tube=.34+.18*cos(7.*a+t)+.18*k+.045*w;
        float ring=1.31+tube*cos(b);
        return vec3(ring*vec2(cos(a),sin(a)),tube*sin(b)+.59*sin(a*3.+t*.65));
    }
    if(mode<4.5){
        float b=acos(2.*v-1.);
        float shell=1.4+.36*cos(5.*a+t)*sin(4.*b+t*.4)+.5*w*w;
        return shell*vec3(sin(b)*cos(a),sin(b)*sin(a),cos(b));
    }
    a=floor(u*112.)*tau/112.+.009*w;
    float bar=.83+v*(.38+.5*sound.y+.6*pow(abs(sin(a*6.+t*2.)*cos(a*11.-t)),2.));
    return vec3(bar*vec2(cos(a),sin(a)),.22*sin(a*4.+t)+.055*h);
}
void main(){
    float t=clockData.x;
    vec4 q=fract(seed+vec4(clockData.w*.137,0.,0.,0.));
    if(q.w>shape.w){
        gl_Position=vec4(3.,3.,0.,1.);
        gl_PointSize=1.;
        return;
    }
    vec3 p;
    if(shape.z<=0.)p=pattern(shape.x,t,q);
    else if(shape.z>=1. || shape.x==shape.y)p=pattern(shape.y,t,q);
    else p=mix(pattern(shape.x,t,q),pattern(shape.y,t,q),shape.z);
    p.xy=turn(p.xy,rotations.xy);
    p.yz=turn(p.yz,rotations.zw);
    p.xz=turn(p.xz,rotationGain.xy);
    p*=1.+.12*sound.x+.12*sound.y;
    p*=1.-.92*eventData.z;
    if(eventData.x!=0.)p+=eventData.x*normalize(seed.xyz-.5)*(.6+2.6*q.w);
#ifdef WARP
    p.z+=eventData.y*2.*q.w;
#endif
    float z=3.25-p.z-.8*lens.z;
    vec2 uv=p.xy*1.48/max(.2,z);
    uv.x/=clockData.y;
    gl_Position=vec4(uv,0.,1.);
    float intensity=smoothstep(.2,1.,z)*(1.-smoothstep(4.,6.,z));
    glow=rotationGain.z*intensity*(.16+.68*q.w*q.w)*(.65+lens.w+sound.z*.42+sound.w*q.x*.55);
    gl_PointSize=clamp(clockData.z*(.45+q.z*q.z*1.7)*2.8/max(z,.5),1.,clockData.z*3.);
#ifdef WARP
    axis=normalize(uv+vec2(.00001));
    streak=1.+eventData.y*6.;
    gl_PointSize*=streak;
#endif
    if(z<.2)gl_Position=vec4(3.,3.,0.,1.);
}
