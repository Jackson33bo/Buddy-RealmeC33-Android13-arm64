#include "vision.h"

#include <algorithm>
#include <memory>
#include <cmath>
#include <opencv2/imgproc.hpp>
#include <tesseract/baseapi.h>
#include <tesseract/resultiterator.h>

namespace buddy {

Vision::~Vision() {
    if (tess) {
        tess->End();
        delete tess;
    }
}

bool Vision::init(const std::string &dataDir, const std::string &langs) {
    // Keep native work parallel but bounded: many Android CPUs have 4 small cores, and OpenCV's
    // default worker count can oversubscribe them alongside the UI and Tesseract.
    cv::setUseOptimized(true);
    cv::setNumThreads(2);
    tess = new tesseract::TessBaseAPI();
    // OEM_TESSERACT_ONLY: the classic pattern matcher, not the LSTM network
    if (tess->Init(dataDir.c_str(), langs.c_str(), tesseract::OEM_TESSERACT_ONLY) != 0) {
        delete tess;
        tess = nullptr;
        return false;
    }
    tess->SetVariable("debug_file", "/dev/null");
    tess->SetVariable("classify_enable_learning", "0"); // the same screen reads the same every time
    tess->SetVariable("tessedit_char_blacklist", "ﬁﬂ|¦"); // ligatures the classic engine sees in "ti", "fl"
    return true;
}

// Dark text on a light background everywhere: where the surroundings are dark (dark theme, filled button), invert.
static cv::Mat normalizePolarity(const cv::Mat &gray) {
    cv::Mat small, background;
    cv::resize(gray, small, cv::Size(), 0.25, 0.25, cv::INTER_AREA);
    cv::medianBlur(small, small, 15);
    cv::resize(small, background, gray.size(), 0, 0, cv::INTER_NEAREST);
    cv::Mat out = gray.clone();
    cv::Mat inverted;
    cv::bitwise_not(gray, inverted);
    inverted.copyTo(out, background < 140);
    return out;
}

static bool hasLetterOrDigit(const std::string &s) {
    for (unsigned char c : s) {
        if (std::isalnum(c) || c >= 0xC3) return true;
    }
    return false;
}

std::vector<Element> Vision::read(const cv::Mat &gray) {
    std::vector<Element> out;
    if (!tess) return out;
    // Do not enlarge full-height phone captures: upscaling 1080x2400 to 1350x3000 adds 56% pixels
    // for OCR to process without adding real detail. Keep a small boost only for genuinely small captures.
    const double maxSide = std::max(gray.cols, gray.rows);
    const double scale = (maxSide <= 1600 && gray.cols <= 1200) ? 1.15 : 1.0;
    cv::Mat big;
    cv::resize(normalizePolarity(gray), big, cv::Size(), scale, scale, cv::INTER_CUBIC);
    tess->SetPageSegMode(tesseract::PSM_SPARSE_TEXT);
    tess->SetImage(big.data, big.cols, big.rows, 1, static_cast<int>(big.step));
    tess->SetSourceResolution(300);
    if (tess->Recognize(nullptr) != 0) return out;

    struct Word { std::string text; cv::Rect box; int conf; };
    std::vector<Word> words;
    std::unique_ptr<tesseract::ResultIterator> it(tess->GetIterator());
    const auto level = tesseract::RIL_WORD;
    if (it) {
        do {
            std::unique_ptr<char[]> t(it->GetUTF8Text(level));
            if (!t) continue;
            std::string text(t.get());
            const int conf = static_cast<int>(it->Confidence(level));
            int l, tp, r, b;
            if (!it->BoundingBox(level, &l, &tp, &r, &b)) continue;
            cv::Rect box(static_cast<int>(l / scale), static_cast<int>(tp / scale),
                         static_cast<int>((r - l) / scale), static_cast<int>((b - tp) / scale));
            // noise: unsure, without a single letter or digit, or a sliver
            if (conf < 55 || !hasLetterOrDigit(text) || box.height < 8 || box.width < 4) continue;
            if (text.size() == 1 && conf < 75) continue;
            words.push_back({text, box, conf});
        } while (it->Next(level));
    }
    tess->Clear();

    // a lone character much taller than the text around it is a drawing (a round icon read as "0")
    if (words.size() > 2) {
        std::vector<int> heights;
        for (const Word &w : words) heights.push_back(w.box.height);
        std::nth_element(heights.begin(), heights.begin() + heights.size() / 2, heights.end());
        const int typical = heights[heights.size() / 2];
        words.erase(std::remove_if(words.begin(), words.end(), [typical](const Word &w) {
            return w.text.size() == 1 && w.box.height > typical * 13 / 10;
        }), words.end());
    }

    // words on one line and close together are one label
    std::sort(words.begin(), words.end(), [](const Word &a, const Word &b) { return a.box.x < b.box.x; });
    std::vector<Word> lines;
    for (const Word &w : words) {
        bool joined = false;
        for (Word &l : lines) {
            const int h = std::max(l.box.height, w.box.height);
            const int dy = std::abs((l.box.y + l.box.height / 2) - (w.box.y + w.box.height / 2));
            const int gap = w.box.x - (l.box.x + l.box.width);
            if (dy < h / 2 && gap < h && gap > -h / 2) {
                l.text += (gap * 8 < h ? "" : " ") + w.text; // (a word it cut in two has no space between)
                l.box |= w.box;
                l.conf = std::min(l.conf, w.conf);
                joined = true;
                break;
            }
        }
        if (!joined) lines.push_back(w);
    }
    for (const Word &l : lines) out.push_back({"text", l.text, l.box, l.conf});
    return out;
}

static double overlap(const cv::Rect &a, const cv::Rect &b) { // share of a that is inside b
    return a.area() == 0 ? 0 : static_cast<double>((a & b).area()) / a.area();
}

// The label of one box, read on its own: black on white whatever its colours were.
bool Vision::readBox(const cv::Mat &gray, const cv::Rect &box, Element &label) {
    if (!tess) return false;
    const int mx = std::max(4, box.height / 5), my = std::max(3, box.height / 8); // (without the border)
    cv::Rect inner(box.x + mx, box.y + my, box.width - 2 * mx, box.height - 2 * my);
    inner &= cv::Rect(0, 0, gray.cols, gray.rows);
    if (inner.width < 16 || inner.height < 12) return false;
    cv::Mat crop, bin;
    gray(inner).copyTo(crop);
    cv::threshold(crop, bin, 0, 255, cv::THRESH_BINARY | cv::THRESH_OTSU);
    if (cv::countNonZero(bin) < static_cast<int>(bin.total() / 2)) cv::bitwise_not(bin, bin);
    if (cv::countNonZero(bin) > static_cast<int>(bin.total() * 0.995)) return false; // blank
    tess->SetPageSegMode(tesseract::PSM_SINGLE_LINE);
    tess->SetImage(bin.data, bin.cols, bin.rows, 1, static_cast<int>(bin.step));
    tess->SetSourceResolution(300);
    std::unique_ptr<char[]> t(tess->GetUTF8Text());
    const int conf = tess->MeanTextConf();
    tess->Clear();
    std::string text(t ? t.get() : "");
    while (!text.empty() && std::isspace(static_cast<unsigned char>(text.back()))) text.pop_back();
    if (conf < 65 || text.size() < 2 || !hasLetterOrDigit(text)) return false;
    label = {"text", text, inner, conf};
    return true;
}

std::vector<Element> Vision::analyze(const cv::Mat &rgba, bool shapes) {
    cv::Mat gray;
    cv::cvtColor(rgba, gray, cv::COLOR_RGBA2GRAY);
    std::vector<Element> found = read(gray);
    if (!shapes) return found;

    const double unit = std::min(gray.cols, gray.rows) / 360.0; // about one dp on a phone
    cv::Mat edges;
    cv::Canny(gray, edges, 20, 60);
    cv::dilate(edges, edges, cv::getStructuringElement(cv::MORPH_RECT, cv::Size(3, 3)));

    // buttons: a filled or outlined box that closely holds a label
    std::vector<std::vector<cv::Point>> contours;
    cv::findContours(edges, contours, cv::RETR_LIST, cv::CHAIN_APPROX_SIMPLE);
    std::vector<cv::Rect> boxes;
    for (const auto &c : contours) {
        const cv::Rect r = cv::boundingRect(c);
        if (r.height < 24 * unit || r.height > 96 * unit || r.width < 40 * unit || r.width > gray.cols * 0.97) continue;
        std::vector<cv::Point> hull;
        cv::convexHull(c, hull);
        if (cv::contourArea(hull) < 0.78 * r.area()) continue;
        boxes.push_back(r);
    }
    std::sort(boxes.begin(), boxes.end(), [](const cv::Rect &a, const cv::Rect &b) { return a.area() < b.area(); });
    std::vector<Element> buttons;
    int reads = 0;
    for (const cv::Rect &r : boxes) {
        bool taken = false;
        for (const Element &b : buttons) taken = taken || overlap(b.box, r) > 0.8 || overlap(r, b.box) > 0.8;
        if (taken) continue;
        std::string label;
        int conf = 100, lines = 0;
        bool written = false; // text was read in it already, if not as a button's one label (a row, a card)
        for (const Element &t : found) {
            written = written || overlap(t.box, r) > 0.5;
            if (overlap(t.box, r) < 0.9 || r.height > t.box.height * 4.5) continue;
            label += (label.empty() ? "" : " ") + t.text;
            conf = std::min(conf, t.conf);
            lines++;
        }
        Element inside;
        // (at most a dozen extra reads per screen, of what can be a button: each costs time and battery)
        if (lines == 0 && !written && reads < 12 && r.height <= 64 * unit && r.width >= r.height * 1.6) {
            reads++;
            if (readBox(gray, r, inside)) {
                found.push_back(inside);
                label = inside.text;
                conf = inside.conf;
                lines = 1;
            }
        }
        if (lines == 1) buttons.push_back({"button", label, r, conf});
    }

    // icons: small, roughly square marks that are not text
    cv::Mat blobs;
    const int k = std::max(3, static_cast<int>(4 * unit)) | 1;
    cv::dilate(edges, blobs, cv::getStructuringElement(cv::MORPH_RECT, cv::Size(k, k)));
    contours.clear();
    cv::findContours(blobs, contours, cv::RETR_LIST, cv::CHAIN_APPROX_SIMPLE);
    std::vector<Element> icons;
    for (const auto &c : contours) {
        const cv::Rect r = cv::boundingRect(c);
        if (r.width < 14 * unit || r.height < 14 * unit || r.width > 64 * unit || r.height > 64 * unit) continue;
        const double ratio = static_cast<double>(r.width) / r.height;
        if (ratio < 0.6 || ratio > 1.7) continue;
        bool skip = false;
        for (const Element &t : found) skip = skip || overlap(r, t.box) > 0.3 || overlap(t.box, r) > 0.6;
        for (const Element &i : icons) skip = skip || overlap(r, i.box) > 0.5 || overlap(i.box, r) > 0.5;
        if (!skip) icons.push_back({"icon", "", r, 60});
        if (icons.size() >= 40) break;
    }

    found.insert(found.end(), buttons.begin(), buttons.end());
    found.insert(found.end(), icons.begin(), icons.end());
    std::sort(found.begin(), found.end(), [](const Element &a, const Element &b) {
        return std::abs(a.box.y - b.box.y) > 10 ? a.box.y < b.box.y : a.box.x < b.box.x;
    });
    return found;
}

static void escape(std::string &out, const std::string &s) {
    for (unsigned char c : s) {
        if (c == '"' || c == '\\') {
            out += '\\';
            out += static_cast<char>(c);
        } else if (c < 0x20) {
            out += ' ';
        } else {
            out += static_cast<char>(c);
        }
    }
}

std::string toJson(const std::vector<Element> &elements, int width, int height) {
    std::string j = "{\"width\":" + std::to_string(width) + ",\"height\":" + std::to_string(height) + ",\"elements\":[";
    for (size_t i = 0; i < elements.size(); i++) {
        const Element &e = elements[i];
        if (i) j += ',';
        j += std::string("{\"type\":\"") + e.type + "\",\"text\":\"";
        escape(j, e.text);
        j += "\",\"x\":" + std::to_string(e.box.x) + ",\"y\":" + std::to_string(e.box.y)
             + ",\"w\":" + std::to_string(e.box.width) + ",\"h\":" + std::to_string(e.box.height)
             + ",\"conf\":" + std::to_string(e.conf) + "}";
    }
    return j + "]}";
}

} // namespace buddy
