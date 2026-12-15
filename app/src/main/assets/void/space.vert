precision highp float;
attribute vec4 seed;
uniform vec4 clockData; // seconds, aspect, pixels per point, track seed
uniform vec4 shape; // previous, current, transition, density
uniform vec4 sound; // kick, bass, snare, hats
uniform vec4 lens; // camera, rotation, zoom, light
uniform vec4 eventData; // burst, warp, collapse, melody
varying float glow;
varying float streak;
varying vec2 axis;
const float tau=6.2831853;
mat2 turn(float a){return mat2(cos(a),sin(a),-sin(a),cos(a));}
vec3 pattern(float mode,float t,vec4 q){
    float u=q.x,v=q.y,w=q.z,h=q.w;
    float a=tau*u;
    float r=sqrt(v);
    float k=eventData.w;
    if(mode<0.5){
        float z=fract(v+t*.086);
        a+=z*3.4+t*.1;
        float wall=1.23+.15*sin(6.*a+z*12.+t)+.32*w*w+.09*k;
        return vec3(wall*vec2(cos(a),sin(a)),z*6.-2.85);
    }
    if(mode<1.5){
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
    vec3 p=pattern(shape.y,t,q);
    if(shape.z<1.)p=mix(pattern(shape.x,t,q),p,shape.z);
    float warp=eventData.y;
    p.xy*=turn(.16*t+lens.y*3.);
    p.yz*=turn(.34*sin(.25*t)+.83*(lens.x-.5));
    p.xz*=turn(.25*cos(t*.21));
    p*=1.+.12*sound.x+.12*sound.y;
    p*=1.-.92*eventData.z;
    p+=eventData.x*normalize(seed.xyz-.5)*(.6+2.6*q.w);
    p.z+=warp*2.*q.w;
    float z=3.25-p.z-.8*lens.z;
    vec2 uv=p.xy*1.48/max(.2,z);
    uv.x/=clockData.y;
    gl_Position=vec4(uv,0.,1.);
    float intensity=smoothstep(.2,1.,z)*(1.-smoothstep(4.,6.,z));
    glow=intensity*(.16+.68*q.w*q.w)*(.65+lens.w+sound.z*.42+sound.w*q.x*.55);
    axis=normalize(uv+vec2(.00001));
    streak=1.+warp*6.;
    gl_PointSize=clamp(clockData.z*(.45+q.z*q.z*1.7)*2.8/max(z,.5),1.,clockData.z*3.)*streak;
    if(q.w>shape.w || z<.2)gl_Position=vec4(3.,3.,0.,1.);
}
