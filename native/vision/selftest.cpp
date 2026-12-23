// The Android build of the vision core as a static program: it runs on any ARM64 Linux, so the APK's own code is
// tested on a real ARM processor (CI). selftest <tessdata dir> <image.ppm>
#include <cstdarg>
#include <cstdio>
#include <fstream>
#include <string>
#include <vector>
#include <opencv2/imgproc.hpp>
#include "vision.h"

// (liblog has no static version)
extern "C" int __android_log_print(int, const char *, const char *, ...) { return 0; }
extern "C" int __android_log_write(int, const char *, const char *) { return 0; }
extern "C" int __android_log_vprint(int, const char *, const char *, va_list) { return 0; }

int main(int argc, char **argv) {
    if (argc < 3) return 2;
    std::ifstream in(argv[2], std::ios::binary);
    std::string magic;
    int w = 0, h = 0, max = 0;
    in >> magic >> w >> h >> max;
    in.get();
    if (magic != "P6" || w <= 0 || h <= 0) return 4;
    std::vector<unsigned char> rgb(static_cast<size_t>(w) * h * 3);
    in.read(reinterpret_cast<char *>(rgb.data()), static_cast<std::streamsize>(rgb.size()));
    cv::Mat rgba;
    cv::cvtColor(cv::Mat(h, w, CV_8UC3, rgb.data()), rgba, cv::COLOR_RGB2RGBA);
    buddy::Vision v;
    if (!v.init(argv[1], "spa+eng")) return 3;
    for (int i = 0; i < 2; i++) { // twice: the app keeps the engine for the next screen
        auto found = v.analyze(rgba, true);
        if (i == 1) puts(buddy::toJson(found, w, h).c_str());
    }
    return 0;
}
