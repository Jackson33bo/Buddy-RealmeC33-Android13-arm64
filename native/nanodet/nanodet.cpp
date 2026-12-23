#include "nanodet.h"
#include <algorithm>
#include <cmath>

const char *const COCO_LABELS[80] = {
    "person", "bicycle", "car", "motorcycle", "airplane", "bus", "train", "truck", "boat", "traffic light",
    "fire hydrant", "stop sign", "parking meter", "bench", "bird", "cat", "dog", "horse", "sheep", "cow",
    "elephant", "bear", "zebra", "giraffe", "backpack", "umbrella", "handbag", "tie", "suitcase", "frisbee",
    "skis", "snowboard", "sports ball", "kite", "baseball bat", "baseball glove", "skateboard", "surfboard",
    "tennis racket", "bottle", "wine glass", "cup", "fork", "knife", "spoon", "bowl", "banana", "apple",
    "sandwich", "orange", "broccoli", "carrot", "hot dog", "pizza", "donut", "cake", "chair", "couch",
    "potted plant", "bed", "dining table", "toilet", "tv", "laptop", "mouse", "remote", "keyboard", "cell phone",
    "microwave", "oven", "toaster", "sink", "refrigerator", "book", "clock", "vase", "scissors", "teddy bear",
    "hair drier", "toothbrush"};

static float iou(const Box &a, const Box &b) {
    float w = std::max(0.f, std::min(a.x2, b.x2) - std::max(a.x1, b.x1));
    float h = std::max(0.f, std::min(a.y2, b.y2) - std::max(a.y1, b.y1));
    float i = w * h;
    float u = (a.x2 - a.x1) * (a.y2 - a.y1) + (b.x2 - b.x1) * (b.y2 - b.y1) - i;
    return u <= 0 ? 0 : i / u;
}

std::vector<Box> nanodet_detect(ncnn::Net &net, ncnn::Mat &in, float threshold, float nms) {
    const float mean[3] = {103.53f, 116.28f, 123.675f};
    const float norm[3] = {0.017429f, 0.017507f, 0.017125f};
    in.substract_mean_normalize(mean, norm);
    ncnn::Extractor ex = net.create_extractor();
    ncnn::Mat out;
    std::vector<Box> found;
    if (ex.input("data", in) != 0 || ex.extract("output", out) != 0) return found;
    // one row per grid point: 80 class scores, then 4 distributions of 8 bins (left, top, right, bottom)
    const int strides[4] = {8, 16, 32, 64};
    int row = 0;
    for (int stride : strides) {
        int n = (int) std::ceil(416.f / stride);
        for (int gy = 0; gy < n; gy++) {
            for (int gx = 0; gx < n; gx++, row++) {
                if (row >= out.h || out.w < 112) return found;
                const float *p = out.row(row);
                int label = (int) (std::max_element(p, p + 80) - p);
                float score = p[label];
                if (score < threshold) continue;
                float d[4];
                for (int side = 0; side < 4; side++) {
                    const float *bins = p + 80 + side * 8;
                    float top = *std::max_element(bins, bins + 8), sum = 0, weighted = 0;
                    for (int k = 0; k < 8; k++) {
                        float e = std::exp(bins[k] - top);
                        sum += e;
                        weighted += e * k;
                    }
                    d[side] = weighted / sum * stride;
                }
                float cx = (float) gx * stride, cy = (float) gy * stride;
                found.push_back({std::max(0.f, cx - d[0]), std::max(0.f, cy - d[1]),
                                 std::min(416.f, cx + d[2]), std::min(416.f, cy + d[3]), score, label});
            }
        }
    }
    std::sort(found.begin(), found.end(), [](const Box &a, const Box &b) { return a.score > b.score; });
    std::vector<Box> kept;
    for (const Box &b : found) {
        bool covered = false;
        for (const Box &k : kept)
            if (k.label == b.label && iou(k, b) > nms) { covered = true; break; }
        if (!covered) kept.push_back(b);
        if (kept.size() >= 20) break;
    }
    return kept;
}
