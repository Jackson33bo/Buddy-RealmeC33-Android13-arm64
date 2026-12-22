// Buddy Vision: classic computer vision (OpenCV) + classic OCR (Tesseract legacy engine). No neural networks.
#pragma once
#include <string>
#include <vector>
#include <opencv2/core.hpp>

namespace tesseract { class TessBaseAPI; }

namespace buddy {

struct Element {
    const char *type; // "text", "button" or "icon"
    std::string text; // empty for an icon
    cv::Rect box;     // in pixels of the analyzed image
    int conf;         // 0..100
};

class Vision {
public:
    ~Vision();
    bool init(const std::string &dataDir, const std::string &langs);
    std::vector<Element> analyze(const cv::Mat &rgba, bool shapes);
private:
    tesseract::TessBaseAPI *tess = nullptr;
    std::vector<Element> read(const cv::Mat &gray);
    bool readBox(const cv::Mat &gray, const cv::Rect &box, Element &label);
};

std::string toJson(const std::vector<Element> &elements, int width, int height);

} // namespace buddy
