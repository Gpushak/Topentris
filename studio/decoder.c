#define MINIMP3_IMPLEMENTATION
#define MINIMP3_NO_SIMD
#define MINIMP3_ONLY_MP3
#include "minimp3.h"
#include "opus.h"

#ifdef _WIN32
#define API __declspec(dllexport)
#else
#define API __attribute__((visibility("default")))
#endif

API int state_size(int channels) {
    return channels ? opus_decoder_get_size(channels) : sizeof(mp3dec_t);
}

API int start_opus(void *state, int channels, int gain) {
    int err = opus_decoder_init(state, 48000, channels);
    return err ? err : opus_decoder_ctl(state, OPUS_SET_GAIN(gain));
}

API int read_opus(void *state, const unsigned char *in, int len, short *pcm) {
    return opus_decode(state, in, len, pcm, 5760, 0);
}

API int read_mp3(void *state, const unsigned char *in, int len, short *pcm, int *metadata) {
    mp3dec_frame_info_t info = {0};
    int frames = mp3dec_decode_frame(state, in, len, pcm, &info);
    metadata[0] = info.frame_bytes;
    metadata[1] = info.hz;
    metadata[2] = info.channels;
    return frames;
}
