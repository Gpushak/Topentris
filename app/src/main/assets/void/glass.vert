precision mediump float;
attribute vec2 corner;
uniform vec2 viewport;
uniform vec4 box;
varying vec2 local;
void main() {
    local = corner * box.zw;
    gl_Position = vec4((box.xy + local) * 2.0 / viewport - 1.0, 0., 1.);
}
