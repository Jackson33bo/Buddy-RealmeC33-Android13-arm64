// Runs the vision core on a computer: hosttest <tessdata dir> <image> (see tests/vision.py).
#include <chrono>
#include <cstdio>
#include <opencv2/imgcodecs.hpp>
#include <opencv2/imgproc.hpp>
#include "vision.h"

int main(int argc, char **argv) {
    if (argc < 3) return 2;
    buddy::Vision v;
    if (!v.init(argv[1], "spa+eng")) return 3;
    cv::Mat img = cv::imread(argv[2]), rgba;
    if (img.empty()) return 4;
    cv::cvtColor(img, rgba, cv::COLOR_BGR2RGBA);
    auto t = std::chrono::steady_clock::now();
    auto found = v.analyze(rgba, true);
    fprintf(stderr, "%lld ms\n", static_cast<long long>(std::chrono::duration_cast<std::chrono::milliseconds>(
            std::chrono::steady_clock::now() - t).count()));
    puts(buddy::toJson(found, img.cols, img.rows).c_str());
    return 0;
}
