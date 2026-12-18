package com.smarttimetable.admin.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic visual grid & color-shading extractor for scanned Academic Calendar PDFs/images
 * formatted as multi-month tabular sheets (e.g., Day column + N month columns of date/event pairs).
 */
final class ScannedCalendarMatrixExtractor {

    private static final Pattern YEAR_PAIR = Pattern.compile("\\b(20\\d{2})\\s*[-–/]\\s*(20\\d{2})\\b");

    private ScannedCalendarMatrixExtractor() {
    }

    static byte[] renderFirstPageAsPng(byte[] fileBytes, String contentType) {
        if (fileBytes == null || fileBytes.length == 0) return null;
        try {
            BufferedImage img = loadFirstPageImage(fileBytes, contentType);
            if (img == null) return null;
            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            ImageIO.write(img, "png", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    static List<Map<String, Object>> extractHolidays(
            byte[] fileBytes,
            String contentType,
            LocalDate startDateHint,
            String academicYearHint,
            String semesterHint) {
        if (fileBytes == null || fileBytes.length == 0) return List.of();
        List<Map<String, Object>> all = new ArrayList<>();
        boolean isPdf = (contentType != null && contentType.toLowerCase(Locale.ENGLISH).contains("pdf"))
                || isPdfMagic(fileBytes);
        try {
            if (isPdf) {
                try (PDDocument doc = PDDocument.load(fileBytes)) {
                    PDFRenderer renderer = new PDFRenderer(doc);
                    int pages = Math.min(doc.getNumberOfPages(), 4);
                    for (int p = 0; p < pages; p++) {
                        BufferedImage pageImg = renderer.renderImageWithDPI(p, 200f);
                        all.addAll(extractFromImage(pageImg, startDateHint, academicYearHint, semesterHint));
                    }
                }
            } else {
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(fileBytes));
                if (img != null) {
                    all.addAll(extractFromImage(img, startDateHint, academicYearHint, semesterHint));
                }
            }
        } catch (Exception ignored) {
            // Best-effort visual extraction; text/AI extractors remain active
        }
        return all;
    }

    private static BufferedImage loadFirstPageImage(byte[] fileBytes, String contentType) throws Exception {
        boolean isPdf = (contentType != null && contentType.toLowerCase(Locale.ENGLISH).contains("pdf"))
                || isPdfMagic(fileBytes);
        if (isPdf) {
            try (PDDocument doc = PDDocument.load(fileBytes)) {
                if (doc.getNumberOfPages() <= 0) return null;
                return new PDFRenderer(doc).renderImageWithDPI(0, 200f);
            }
        }
        return ImageIO.read(new ByteArrayInputStream(fileBytes));
    }

    private static boolean isPdfMagic(byte[] bytes) {
        return bytes.length >= 4 && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F';
    }

    static List<Map<String, Object>> extractFromImage(
            BufferedImage rawImg,
            LocalDate startDateHint,
            String academicYearHint,
            String semesterHint) {
        if (rawImg == null || rawImg.getWidth() < 400 || rawImg.getHeight() < 400) {
            return List.of();
        }
        // Normalize resolution scale proportionally if caller uploaded lower/higher DPI image
        BufferedImage img = deskew(rawImg);
        int w = img.getWidth();
        int h = img.getHeight();
        int[] vLines = findGridVLines(img);
        if (vLines.length < 6) {
            return List.of();
        }

        // Day column is vLines[0]..vLines[1]; each month column pair starts with a narrow day-number column
        int minNarrowW = Math.max(18, (int) Math.round(w * 0.012));
        int maxNarrowW = Math.max(40, (int) Math.round(w * 0.030));
        int minColSpacing = Math.max(85, (int) Math.round(w * 0.060));
        List<int[]> monthCols = new ArrayList<>();
        int prevDateX = vLines[0];
        for (int i = 1; i < vLines.length - 1; i++) {
            int cw = vLines[i + 1] - vLines[i];
            if (cw >= minNarrowW && cw <= maxNarrowW && (monthCols.isEmpty() || vLines[i] - prevDateX >= minColSpacing)) {
                monthCols.add(new int[]{vLines[i], vLines[i + 1], 0});
                prevDateX = vLines[i];
            }
        }
        if (monthCols.size() < 2) {
            return List.of();
        }
        for (int k = 0; k < monthCols.size(); k++) {
            monthCols.get(k)[2] = (k + 1 < monthCols.size()) ? monthCols.get(k + 1)[0] : vLines[vLines.length - 1];
        }

        int[] rowLines = detectRowLines(img, vLines, monthCols);
        if (rowLines.length < 30) {
            return List.of();
        }
        int hdrBotIdx = 0;
        if (rowLines.length >= 38) {
            hdrBotIdx = 1;
        } else if (rowLines.length >= 31 && (rowLines[1] - rowLines[0]) < (rowLines[2] - rowLines[1]) * 1.15) {
            // Check whether row 0 is likely a month header strip (~25-35px) before Mon..Mon(35)
            int dataIf1 = rowLines.length - 2;
            if (dataIf1 >= 34 && dataIf1 <= 36) hdrBotIdx = 1;
        }
        int numDataRows = rowLines.length - 1 - hdrBotIdx;
        if (numDataRows < 28) {
            return List.of();
        }

        // Measure first & last inked row in each month's narrow date-number column
        int[] obsOffset = new int[monthCols.size()];
        int[] obsLen = new int[monthCols.size()];
        int scanRows = Math.min(numDataRows, 36);
        for (int m = 0; m < monthCols.size(); m++) {
            int[] mc = monthCols.get(m);
            int firstR = -1;
            int lastR = -1;
            int x1 = Math.min(mc[1] - 2, mc[0] + Math.max(4, (mc[1] - mc[0]) / 6));
            int x2 = Math.max(x1, mc[1] - Math.max(4, (mc[1] - mc[0]) / 6));
            for (int r = 0; r < scanRows; r++) {
                int y1 = rowLines[hdrBotIdx + r] + 4;
                int y2 = rowLines[hdrBotIdx + r + 1] - 4;
                if (y2 <= y1) continue;
                int ink = 0;
                for (int y = y1; y <= y2; y++) {
                    for (int x = x1; x <= x2; x++) {
                        int rgb = img.getRGB(x, y);
                        if (luminance(rgb) < 130) ink++;
                    }
                }
                if (ink >= 5) {
                    if (firstR == -1) firstR = r;
                    lastR = r;
                }
            }
            obsOffset[m] = firstR;
            obsLen[m] = (firstR >= 0 && lastR >= firstR) ? (lastR - firstR + 1) : 0;
        }

        YearMonth startYm = matchBestStartMonth(monthCols.size(), obsOffset, obsLen, startDateHint, academicYearHint, semesterHint);
        if (startYm == null) {
            return List.of();
        }

        List<Map<String, Object>> results = new ArrayList<>();
        Set<LocalDate> greenDatesAll = new HashSet<>();

        // Pass 1: Detect green-shaded holiday cells for each month
        for (int m = 0; m < monthCols.size(); m++) {
            YearMonth ym = startYm.plusMonths(m);
            int[] mc = monthCols.get(m);
            int evLeft = mc[1];
            int evRight = mc[2];
            int offset = ym.atDay(1).getDayOfWeek().getValue() - 1;
            for (int day = 1; day <= ym.lengthOfMonth(); day++) {
                int rIdx = hdrBotIdx + offset + (day - 1);
                if (rIdx + 1 >= rowLines.length) break;
                int ry1 = rowLines[rIdx] + 3;
                int ry2 = rowLines[rIdx + 1] - 3;
                int rx1 = evLeft + 4;
                int rx2 = evRight - 4;
                if (ry2 <= ry1 || rx2 <= rx1) continue;
                int total = 0;
                int green = 0;
                for (int y = ry1; y <= ry2; y += 2) {
                    for (int x = rx1; x <= rx2; x += 2) {
                        int rgb = img.getRGB(x, y);
                        int r = (rgb >> 16) & 255;
                        int g = (rgb >> 8) & 255;
                        int b = rgb & 255;
                        total++;
                        if (g > r + 12 && g > b + 12 && g > 60 && r < 205) {
                            green++;
                        }
                    }
                }
                if (total > 0 && (double) green / total > 0.25) {
                    LocalDate dt = ym.atDay(day);
                    greenDatesAll.add(dt);
                    results.add(buildHolidayEntry(dt, "Academic Calendar Holiday"));
                }
            }
        }

        // Pass 2: Detect vertical rotated white-cutout vacation boxes (e.g. "Winter Vacation from 25.12.2026 to 03.01.2027")
        for (int m = 0; m < monthCols.size(); m++) {
            YearMonth ym = startYm.plusMonths(m);
            int[] mc = monthCols.get(m);
            int evLeft = mc[1];
            int evRight = mc[2];
            int evW = evRight - evLeft;
            if (evW < 80) continue;
            int offset = ym.atDay(1).getDayOfWeek().getValue() - 1;
            int minCutoutW = Math.max(28, w / 65);
            int searchEnd = Math.min(evRight - 25, evLeft + Math.max(110, (int) (evW * 0.48)));

            for (int r = 0; r < numDataRows; r++) {
                if (r % 7 != 6) continue; // Sunday gray band
                int rIdx = hdrBotIdx + r;
                if (rIdx + 1 >= rowLines.length) break;
                int midY = (rowLines[rIdx] + rowLines[rIdx + 1]) / 2;

                // Find longest bright-white cutout run inside the left portion of the event cell on a Sunday row
                int bestStart = -1, bestEnd = -1;
                int curStart = -1;
                for (int x = evLeft + 8; x <= searchEnd; x++) {
                    if (luminance(img.getRGB(x, midY)) > 225) {
                        if (curStart < 0) curStart = x;
                    } else {
                        if (curStart >= 0 && (x - 1 - curStart) > (bestEnd - bestStart)) {
                            bestStart = curStart;
                            bestEnd = x - 1;
                        }
                        curStart = -1;
                    }
                }
                if (curStart >= 0 && (searchEnd - curStart) > (bestEnd - bestStart)) {
                    bestStart = curStart;
                    bestEnd = searchEnd;
                }
                if (bestStart < 0 || (bestEnd - bestStart + 1) < minCutoutW) continue;

                // Verify the remainder of the Sunday row to the right is shaded gray (not an unshaded white row)
                int grayRight = 0;
                int totR = 0;
                for (int x = Math.min(evRight - 10, bestEnd + 12); x <= evRight - 12; x++) {
                    totR++;
                    int lum = luminance(img.getRGB(x, midY));
                    if (lum >= 135 && lum <= 205) grayRight++;
                }
                if (totR > 15 && (double) grayRight / totR > 0.50) {
                    int checkX1 = bestStart + 6;
                    int checkX2 = bestEnd - 6;
                    int rTop = r;
                    while (rTop > offset) {
                        int yb = rowLines[hdrBotIdx + rTop];
                        if (hasSolidHBorder(img, yb, checkX1, checkX2, 0.72)) break;
                        rTop--;
                    }
                    int rBot = r;
                    while (rBot + 1 < Math.min(numDataRows, offset + ym.lengthOfMonth() + 4)) {
                        int yb = rowLines[hdrBotIdx + rBot + 1];
                        if (hasSolidHBorder(img, yb, checkX1, checkX2, 0.72)) break;
                        rBot++;
                    }
                    for (int rr = rTop; rr <= rBot; rr++) {
                        int d = rr - offset + 1;
                        if (d >= 1 && d <= ym.lengthOfMonth()) {
                            results.add(buildHolidayEntry(ym.atDay(d), "Vacation / Declared Holiday"));
                        } else if (d > ym.lengthOfMonth() && m + 1 < monthCols.size()) {
                            YearMonth nextYm = ym.plusMonths(1);
                            int nextDay = d - ym.lengthOfMonth();
                            if (nextDay >= 1 && nextDay <= 7) {
                                LocalDate nextDt = nextYm.atDay(nextDay);
                                if (nextDt.getDayOfWeek() == DayOfWeek.SUNDAY || greenDatesAll.contains(nextDt)) {
                                    results.add(buildHolidayEntry(nextDt, "Vacation / Declared Holiday"));
                                } else {
                                    break;
                                }
                            }
                        }
                    }
                }
            }
        }

        return results;
    }

    private static Map<String, Object> buildHolidayEntry(LocalDate date, String label) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("date", date.toString());
        entry.put("endDate", date.toString());
        entry.put("label", label);
        entry.put("type", "HOLIDAY");
        return entry;
    }

    private static YearMonth matchBestStartMonth(
            int colCount,
            int[] obsOffset,
            int[] obsLen,
            LocalDate startDateHint,
            String academicYearHint,
            String semesterHint) {
        int minYear = LocalDate.now().getYear() - 3;
        int maxYear = LocalDate.now().getYear() + 4;
        if (academicYearHint != null) {
            Matcher ym = YEAR_PAIR.matcher(academicYearHint);
            if (ym.find()) {
                int y1 = Integer.parseInt(ym.group(1));
                minYear = Math.min(minYear, y1 - 1);
                maxYear = Math.max(maxYear, y1 + 2);
            }
        }
        if (startDateHint != null) {
            minYear = Math.min(minYear, startDateHint.getYear() - 1);
            maxYear = Math.max(maxYear, startDateHint.getYear() + 1);
        }

        YearMonth best = null;
        int bestScore = Integer.MIN_VALUE;
        for (int yr = minYear; yr <= maxYear; yr++) {
            for (int mo = 1; mo <= 12; mo++) {
                YearMonth cand = YearMonth.of(yr, mo);
                int score = 0;
                for (int m = 0; m < colCount; m++) {
                    if (obsOffset[m] < 0) continue;
                    YearMonth ym = cand.plusMonths(m);
                    int expOff = ym.atDay(1).getDayOfWeek().getValue() - 1;
                    int expLen = ym.lengthOfMonth();
                    if (obsOffset[m] == expOff) score += 20;
                    if (obsLen[m] == expLen) score += 20;
                    else if (Math.abs(obsLen[m] - expLen) == 1) score += 5;
                }
                if (startDateHint != null && cand.equals(YearMonth.from(startDateHint))) {
                    score += 8;
                }
                if ("EVEN".equalsIgnoreCase(semesterHint) && (mo == 12 || mo == 1)) {
                    score += 4;
                } else if ("ODD".equalsIgnoreCase(semesterHint) && (mo == 6 || mo == 7)) {
                    score += 4;
                }
                if (score > bestScore) {
                    bestScore = score;
                    best = cand;
                }
            }
        }
        return bestScore >= colCount * 20 ? best : null;
    }

    private static int[] detectRowLines(BufferedImage img, int[] vLines, List<int[]> monthCols) {
        int h = img.getHeight();
        List<int[]> spans = new ArrayList<>();
        spans.add(new int[]{vLines[0] + 4, vLines[1] - 4});
        for (int[] mc : monthCols) {
            spans.add(new int[]{mc[0] + 4, mc[1] - 4});
        }
        int totalPx = 0;
        for (int[] sp : spans) {
            totalPx += Math.max(0, sp[1] - sp[0] + 1);
        }
        if (totalPx <= 0) return new int[0];

        double[] darkScore = new double[h];
        double[] shadeScore = new double[h];
        for (int y = 0; y < h; y++) {
            int dk = 0;
            int sh = 0;
            for (int[] sp : spans) {
                for (int x = sp[0]; x <= sp[1]; x++) {
                    int lum = luminance(img.getRGB(x, y));
                    if (lum < 145) dk++;
                    if (lum < 210) sh++;
                }
            }
            darkScore[y] = (double) dk / totalPx;
            shadeScore[y] = (double) sh / totalPx;
        }

        List<Integer> hPts = new ArrayList<>();
        int yStart = (int) (h * 0.03);
        int yEnd = (int) (h * 0.94);
        for (int y = yStart; y < yEnd; y++) {
            boolean prevSh = shadeScore[Math.max(0, y - 3)] >= 0.55;
            boolean nextSh = shadeScore[Math.min(h - 1, y + 3)] >= 0.55;
            boolean curSh = shadeScore[y] >= 0.55;
            boolean isThinOutsideShade = darkScore[y] >= 0.50 && !(prevSh && nextSh && curSh);
            boolean isShadeEdge = curSh && (!prevSh || !nextSh) && darkScore[y] >= 0.25;
            if (isThinOutsideShade || isShadeEdge) {
                hPts.add(y);
            }
        }
        int minGap = Math.max(14, (int) Math.round(h * 0.012));
        List<Integer> clean = new ArrayList<>();
        for (int r : cluster(hPts, 6)) {
            if (!clean.isEmpty() && r - clean.get(clean.size() - 1) < minGap) continue;
            clean.add(r);
        }
        return clean.stream().mapToInt(Integer::intValue).toArray();
    }

    private static boolean hasSolidHBorder(BufferedImage img, int y0, int x1, int x2, double ratioThreshold) {
        if (x2 <= x1) return true;
        int h = img.getHeight();
        for (int y = Math.max(0, y0 - 3); y <= Math.min(h - 1, y0 + 3); y++) {
            int dk = 0;
            int tot = x2 - x1 + 1;
            for (int x = x1; x <= x2; x++) {
                if (luminance(img.getRGB(x, y)) < 190) dk++;
            }
            if ((double) dk / tot > ratioThreshold) return true;
        }
        return false;
    }

    private static BufferedImage deskew(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        double bestDeg = 0.0;
        int bestScore = -1;
        int xMin = Math.min(w - 1, 80);
        int xMax = Math.max(xMin + 1, w - 80);
        double neededDark = ((xMax - xMin) / 4.0) * 0.55;
        for (int a = -30; a <= 30; a++) {
            double dy = Math.tan(Math.toRadians(a * 0.1));
            int score = 0;
            for (int y0 = 60; y0 < h - 60; y0 += 4) {
                int dark = 0;
                for (int x = xMin; x < xMax; x += 4) {
                    int y = (int) Math.round(y0 + (x - w / 2.0) * dy);
                    if (y >= 0 && y < h && luminance(src.getRGB(x, y)) < 145) {
                        dark++;
                    }
                }
                if (dark > neededDark) score++;
            }
            if (score > bestScore) {
                bestScore = score;
                bestDeg = a * 0.1;
            }
        }
        if (Math.abs(bestDeg) < 0.05) {
            return src;
        }
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.setTransform(AffineTransform.getRotateInstance(Math.toRadians(-bestDeg), w / 2.0, h / 2.0));
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    private static int[] findGridVLines(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        int y1 = (int) (h * 0.06);
        int y2 = (int) (h * 0.88);
        double neededDark = ((y2 - y1) / 2.0) * 0.45;
        List<Integer> pts = new ArrayList<>();
        for (int x = 0; x < w; x++) {
            int dark = 0;
            for (int y = y1; y < y2; y += 2) {
                if (luminance(img.getRGB(x, y)) < 160) dark++;
            }
            if (dark > neededDark) pts.add(x);
        }
        return cluster(pts, 6);
    }

    private static int[] cluster(List<Integer> pts, int maxGap) {
        if (pts.isEmpty()) return new int[0];
        List<Integer> res = new ArrayList<>();
        int sum = pts.get(0);
        int cnt = 1;
        int prev = pts.get(0);
        for (int i = 1; i < pts.size(); i++) {
            if (pts.get(i) - prev <= maxGap) {
                sum += pts.get(i);
                cnt++;
            } else {
                res.add(sum / cnt);
                sum = pts.get(i);
                cnt = 1;
            }
            prev = pts.get(i);
        }
        res.add(sum / cnt);
        return res.stream().mapToInt(Integer::intValue).toArray();
    }

    private static int luminance(int rgb) {
        return (((rgb >> 16) & 255) + ((rgb >> 8) & 255) + (rgb & 255)) / 3;
    }
}
