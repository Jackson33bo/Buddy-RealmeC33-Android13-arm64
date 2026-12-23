// nanodet_hosttest model.param model.bin image.ppm: prints what is found. Used by CI.
#include <cstdio>
#include <vector>
#include "nanodet.h"

int main(int argc, char **argv) {
    if (argc < 4) return 2;
    ncnn::Net net;
    if (net.load_param(argv[1]) != 0 || net.load_model(argv[2]) != 0) return 2;
    FILE *f = std::fopen(argv[3], "rb");
    int w = 0, h = 0, max = 0;
    if (!f || std::fscanf(f, "P6 %d %d %d", &w, &h, &max) != 3) return 2;
    std::fgetc(f);
    std::vector<unsigned char> rgb((size_t) w * h * 3);
    if (std::fread(rgb.data(), 1, rgb.size(), f) != rgb.size()) return 2;
    std::fclose(f);
    float scale = 416.f / (float) (w > h ? w : h);
    int sw = (int) (w * scale), sh = (int) (h * scale);
    ncnn::Mat small = ncnn::Mat::from_pixels_resize(rgb.data(), ncnn::Mat::PIXEL_RGB2BGR, w, h, sw, sh);
    int left = (416 - sw) / 2, top = (416 - sh) / 2;
    ncnn::Mat in;
    ncnn::copy_make_border(small, in, top, 416 - sh - top, left, 416 - sw - left, ncnn::BORDER_CONSTANT, 0.f);
    for (const Box &b : nanodet_detect(net, in, 0.4f, 0.5f))
        std::printf("%s %.3f %.0f %.0f %.0f %.0f\n", COCO_LABELS[b.label], b.score, (b.x1 - left) / scale,
                    (b.y1 - top) / scale, (b.x2 - left) / scale, (b.y2 - top) / scale);
    return 0;
}
