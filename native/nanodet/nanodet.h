// NanoDet-Plus-m 416 (COCO) on NCNN: the decoder, with no Android in it so it also runs on the build machine.
#pragma once
#include <net.h>
#include <string>
#include <vector>

struct Box { float x1, y1, x2, y2, score; int label; };

extern const char *const COCO_LABELS[80];

// bgr/rgba handling stays with the caller: `in` is the letterboxed 416x416 BGR image, not yet normalised.
std::vector<Box> nanodet_detect(ncnn::Net &net, ncnn::Mat &in, float threshold, float nms);
