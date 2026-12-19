package com.smarttimetable.admin.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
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

    private static final class MatrixGrid {
        final BufferedImage img;
        final int[] vLines;
        final List<int[]> monthCols;
        final int[] rowLines;
        final int hdrBotIdx;
        final int numDataRows;
        final YearMonth startYm;

        MatrixGrid(BufferedImage img, int[] vLines, List<int[]> monthCols, int[] rowLines,
                   int hdrBotIdx, int numDataRows, YearMonth startYm) {
            this.img = img;
            this.vLines = vLines;
            this.monthCols = monthCols;
            this.rowLines = rowLines;
            this.hdrBotIdx = hdrBotIdx;
            this.numDataRows = numDataRows;
            this.startYm = startYm;
        }
    }

    private ScannedCalendarMatrixExtractor() {
    }

    static byte[] renderFirstPageAsPng(byte[] fileBytes, String contentType) {
        if (fileBytes == null || fileBytes.length == 0) return null;
        try {
            BufferedImage img = loadFirstPageImage(fileBytes, contentType);
            if (img == null) return null;
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(img, "png", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    static Map<String, Object> extractMatrixSummary(
            byte[] fileBytes,
            String contentType,
            LocalDate startDateHint,
            String academicYearHint,
            String semesterHint) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Map<String, Object>> all = new ArrayList<>();
        LocalDate minDate = null;
        LocalDate maxDate = null;
        if (fileBytes == null || fileBytes.length == 0) {
            out.put("holidays", all);
            return out;
        }
        boolean isPdf = (contentType != null && contentType.toLowerCase(Locale.ENGLISH).contains("pdf"))
                || isPdfMagic(fileBytes);
        try {
            List<BufferedImage> pages = loadPageImages(fileBytes, isPdf, 4, 200f);
            for (BufferedImage pageImg : pages) {
                MatrixGrid grid = detectGrid(pageImg, startDateHint, academicYearHint, semesterHint);
                if (grid == null) continue;
                LocalDate ms = grid.startYm.atDay(1);
                LocalDate me = grid.startYm.plusMonths(grid.monthCols.size() - 1).atEndOfMonth();
                if (minDate == null || ms.isBefore(minDate)) minDate = ms;
                if (maxDate == null || me.isAfter(maxDate)) maxDate = me;
                all.addAll(extractFromGrid(grid));
            }
        } catch (Exception ignored) {
            // Best-effort visual extraction; text/AI extractors remain active
        }
        out.put("holidays", all);
        if (minDate != null) out.put("matrixStartDate", minDate.toString());
        if (maxDate != null) out.put("matrixEndDate", maxDate.toString());
        return out;
    }

    static List<Map<String, Object>> extractHolidays(
            byte[] fileBytes,
            String contentType,
            LocalDate startDateHint,
            String academicYearHint,
            String semesterHint) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> list = (List<Map<String, Object>>) extractMatrixSummary(
                fileBytes, contentType, startDateHint, academicYearHint, semesterHint).get("holidays");
        return list != null ? list : List.of();
    }

    static Map<String, Object> extractOcrRegions(
            byte[] fileBytes,
            String contentType,
            LocalDate startDateHint,
            String academicYearHint,
            String semesterHint) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Map<String, Object>> cells = new ArrayList<>();
        if (fileBytes == null || fileBytes.length == 0) {
            out.put("cells", cells);
            return out;
        }
        boolean isPdf = (contentType != null && contentType.toLowerCase(Locale.ENGLISH).contains("pdf"))
                || isPdfMagic(fileBytes);
        try {
            List<BufferedImage> pages = loadPageImages(fileBytes, isPdf, 2, 420f);
            if (!pages.isEmpty()) {
                BufferedImage first = deskew(pages.get(0));
                int w = first.getWidth();
                int h = first.getHeight();
                MatrixGrid grid = detectGrid(first, startDateHint, academicYearHint, semesterHint);
                if (grid != null) {
                    LocalDate ms = grid.startYm.atDay(1);
                    LocalDate me = grid.startYm.plusMonths(grid.monthCols.size() - 1).atEndOfMonth();
                    out.put("matrixStartDate", ms.toString());
                    out.put("matrixEndDate", me.toString());
                    int hdrY2 = Math.min(h - 1, Math.max(40, grid.rowLines[grid.hdrBotIdx]));
                    String hdrUrl = cropToDataUrl(grid.img, 0, 0, w - 1, hdrY2, 0, 1.4, true);
                    if (hdrUrl != null) {
                        cells.add(buildOcrCell("header", "HEADER", null, null, null, hdrUrl, null));
                    }
                    int ftrY1 = Math.max(0, grid.rowLines[grid.rowLines.length - 1]);
                    if (h - ftrY1 > 20) {
                        String ftrUrl = cropToDataUrl(grid.img, 0, ftrY1, w - 1, Math.min(h - 1, ftrY1 + (int) (h * 0.10)), 0, 1.4, true);
                        if (ftrUrl != null) {
                            cells.add(buildOcrCell("footer", "FOOTER", null, null, null, ftrUrl, null));
                        }
                    }
                    cells.addAll(extractColoredCellCrops(grid));
                }
            }
        } catch (Exception ignored) {
            // Optional cell-level OCR enhancement
        }
        out.put("cells", cells);
        return out;
    }

    private static List<BufferedImage> loadPageImages(byte[] fileBytes, boolean isPdf, int maxPages, float pdfDpi) throws Exception {
        List<BufferedImage> pages = new ArrayList<>();
        if (isPdf) {
            try (PDDocument doc = PDDocument.load(fileBytes)) {
                PDFRenderer renderer = new PDFRenderer(doc);
                int count = Math.min(doc.getNumberOfPages(), maxPages);
                for (int p = 0; p < count; p++) {
                    pages.add(renderer.renderImageWithDPI(p, pdfDpi));
                }
            }
        } else {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(fileBytes));
            if (img != null) pages.add(img);
        }
        return pages;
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
        MatrixGrid grid = detectGrid(rawImg, startDateHint, academicYearHint, semesterHint);
        return grid != null ? extractFromGrid(grid) : List.of();
    }

    private static MatrixGrid detectGrid(
            BufferedImage rawImg,
            LocalDate startDateHint,
            String academicYearHint,
            String semesterHint) {
        if (rawImg == null || rawImg.getWidth() < 400 || rawImg.getHeight() < 400) {
            return null;
        }
        BufferedImage img = deskew(rawImg);
        int w = img.getWidth();
        int[] vLines = findGridVLines(img);
        if (vLines.length < 6) {
            return null;
        }

        int minNarrowW = Math.max(18, (int) Math.round(w * 0.012));
        int maxNarrowW = Math.max(40, (int) Math.round(w * 0.030));
        int minColSpacing = Math.max(85, (int) Math.round(w * 0.060));
        List<int[]> monthCols = new ArrayList<>();
        for (int i = 1; i < vLines.length - 1; i++) {
            int cw = vLines[i + 1] - vLines[i];
            if (cw >= minNarrowW && cw <= maxNarrowW) {
                int[] cand = new int[]{vLines[i], vLines[i + 1], 0};
                if (!monthCols.isEmpty() && cand[0] - monthCols.get(monthCols.size() - 1)[0] < minColSpacing) {
                    int[] prev = monthCols.get(monthCols.size() - 1);
                    int prevScore = scoreDateColumnCandidate(img, prev[0], prev[1], w);
                    int candScore = scoreDateColumnCandidate(img, cand[0], cand[1], w);
                    if (candScore > prevScore) {
                        monthCols.set(monthCols.size() - 1, cand);
                    }
                } else {
                    monthCols.add(cand);
                }
            }
        }
        if (monthCols.size() < 2) {
            return null;
        }
        for (int k = 0; k < monthCols.size(); k++) {
            monthCols.get(k)[2] = (k + 1 < monthCols.size()) ? monthCols.get(k + 1)[0] : vLines[vLines.length - 1];
        }

        int[] rowLines = detectRowLines(img, vLines, monthCols);
        if (rowLines.length < 30) {
            return null;
        }
        int hdrBotIdx = 0;
        if (rowLines.length >= 38) {
            hdrBotIdx = 1;
        } else if (rowLines.length >= 31 && (rowLines[1] - rowLines[0]) < (rowLines[2] - rowLines[1]) * 1.15) {
            int dataIf1 = rowLines.length - 2;
            if (dataIf1 >= 34) hdrBotIdx = 1;
        }
        int numDataRows = rowLines.length - 1 - hdrBotIdx;
        if (numDataRows < 28) {
            return null;
        }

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
            return null;
        }
        return new MatrixGrid(img, vLines, monthCols, rowLines, hdrBotIdx, numDataRows, startYm);
    }

    private static List<Map<String, Object>> extractFromGrid(MatrixGrid grid) {
        List<Map<String, Object>> results = new ArrayList<>();
        Set<LocalDate> greenDatesAll = new HashSet<>();
        BufferedImage img = grid.img;
        int w = img.getWidth();

        // Pass 1: Detect green-shaded holiday cells for each month
        for (int m = 0; m < grid.monthCols.size(); m++) {
            YearMonth ym = grid.startYm.plusMonths(m);
            int[] mc = grid.monthCols.get(m);
            int evLeft = mc[1];
            int evRight = mc[2];
            int offset = ym.atDay(1).getDayOfWeek().getValue() - 1;
            for (int day = 1; day <= ym.lengthOfMonth(); day++) {
                int rIdx = grid.hdrBotIdx + offset + (day - 1);
                if (rIdx + 1 >= grid.rowLines.length) break;
                int ry1 = grid.rowLines[rIdx] + 3;
                int ry2 = grid.rowLines[rIdx + 1] - 3;
                int rx1 = evLeft + 4;
                int rx2 = evRight - 4;
                if (ry2 <= ry1 || rx2 <= rx1) continue;
                if (isCellDominantlyColor(img, rx1, ry1, rx2, ry2, true)) {
                    LocalDate dt = ym.atDay(day);
                    greenDatesAll.add(dt);
                    results.add(buildHolidayEntry(dt, "Academic Calendar Holiday"));
                }
            }
        }

        // Pass 2: Detect vertical rotated white-cutout vacation boxes (e.g. "Winter Vacation from 25.12.2026 to 03.01.2027")
        for (int m = 0; m < grid.monthCols.size(); m++) {
            YearMonth ym = grid.startYm.plusMonths(m);
            int[] mc = grid.monthCols.get(m);
            int evLeft = mc[1];
            int evRight = mc[2];
            int evW = evRight - evLeft;
            if (evW < 80) continue;
            int offset = ym.atDay(1).getDayOfWeek().getValue() - 1;
            int minCutoutW = Math.max(28, w / 65);
            int searchEnd = Math.min(evRight - Math.max(20, evW / 6), evLeft + Math.max(120, (int) (evW * 0.65)));

            for (int r = 0; r < grid.numDataRows; r++) {
                if (r % 7 != 6) continue;
                int rIdx = grid.hdrBotIdx + r;
                if (rIdx + 1 >= grid.rowLines.length) break;
                int bandY1 = grid.rowLines[rIdx] + 4;
                int bandY2 = grid.rowLines[rIdx + 1] - 4;
                if (bandY2 <= bandY1) continue;

                int[] cutoutSpan = findSundayWhiteCutoutSpan(img, evLeft + 5, searchEnd, bandY1, bandY2, minCutoutW);
                if (cutoutSpan == null) continue;
                int bestStart = cutoutSpan[0];
                int bestEnd = cutoutSpan[1];

                if (isRightSundayBandGray(img, bestEnd, evRight, bandY1, bandY2)) {
                    int checkX1 = bestStart + 6;
                    int checkX2 = bestEnd - 6;
                    int rTop = r;
                    while (rTop > offset) {
                        int yb = grid.rowLines[grid.hdrBotIdx + rTop];
                        if (hasSolidHBorder(img, yb, checkX1, checkX2, 0.72)) break;
                        rTop--;
                    }
                    int rBot = r;
                    while (rBot + 1 < Math.min(grid.numDataRows, offset + ym.lengthOfMonth() + 4)) {
                        int yb = grid.rowLines[grid.hdrBotIdx + rBot + 1];
                        if (hasSolidHBorder(img, yb, checkX1, checkX2, 0.72)) break;
                        rBot++;
                    }
                    LocalDate vacStart = null;
                    LocalDate vacEnd = null;
                    for (int rr = rTop; rr <= rBot; rr++) {
                        int d = rr - offset + 1;
                        if (d >= 1 && d <= ym.lengthOfMonth()) {
                            LocalDate cur = ym.atDay(d);
                            if (vacStart == null) vacStart = cur;
                            vacEnd = cur;
                        } else if (d > ym.lengthOfMonth() && m + 1 < grid.monthCols.size()) {
                            YearMonth nextYm = ym.plusMonths(1);
                            int nextDay = d - ym.lengthOfMonth();
                            if (nextDay >= 1 && nextDay <= 7) {
                                LocalDate nextDt = nextYm.atDay(nextDay);
                                if (nextDt.getDayOfWeek() == DayOfWeek.SUNDAY || greenDatesAll.contains(nextDt)) {
                                    if (vacStart == null) vacStart = nextDt;
                                    vacEnd = nextDt;
                                } else {
                                    break;
                                }
                            }
                        }
                    }
                    if (vacStart != null && vacEnd != null) {
                        Map<String, Object> vacEntry = new LinkedHashMap<>();
                        vacEntry.put("date", vacStart.toString());
                        vacEntry.put("endDate", vacEnd.toString());
                        vacEntry.put("label", "Vacation / Declared Holiday");
                        vacEntry.put("type", "HOLIDAY");
                        results.add(vacEntry);
                    }
                }
            }
        }
        return results;
    }

    private static List<Map<String, Object>> extractColoredCellCrops(MatrixGrid grid) {
        List<Map<String, Object>> crops = new ArrayList<>();
        BufferedImage img = grid.img;
        int w = img.getWidth();
        Set<LocalDate> greenDatesAll = new HashSet<>();
        int cellSeq = 0;

        for (int m = 0; m < grid.monthCols.size(); m++) {
            YearMonth ym = grid.startYm.plusMonths(m);
            int[] mc = grid.monthCols.get(m);
            int evLeft = mc[1];
            int evRight = mc[2];
            int offset = ym.atDay(1).getDayOfWeek().getValue() - 1;
            for (int day = 1; day <= ym.lengthOfMonth(); day++) {
                int rIdx = grid.hdrBotIdx + offset + (day - 1);
                if (rIdx + 1 >= grid.rowLines.length) break;
                int ry1 = grid.rowLines[rIdx] + 2;
                int ry2 = grid.rowLines[rIdx + 1] - 2;
                int rx1 = evLeft + 1;
                int rx2 = Math.min(w - 1, evRight);
                if (ry2 <= ry1 || rx2 <= rx1) continue;

                boolean isGreen = isCellDominantlyColor(img, rx1, ry1, rx2, ry2, true);
                boolean isYellow = !isGreen && isCellDominantlyColor(img, rx1, ry1, rx2, ry2, false);
                if (!isGreen && !isYellow) continue;

                LocalDate dt = ym.atDay(day);
                if (isGreen) greenDatesAll.add(dt);
                String dataUrl = cropToDataUrl(img, rx1, ry1, rx2, ry2, 0, 2.6, false);
                if (dataUrl != null) {
                    crops.add(buildOcrCell(
                            "cell_" + (++cellSeq),
                            isGreen ? "HOLIDAY" : "YELLOW",
                            dt.toString(),
                            dt.toString(),
                            dt.getDayOfWeek().name(),
                            dataUrl,
                            null));
                }
            }
        }

        // Also capture vertical rotated vacation cutout boxes for upright OCR
        for (int m = 0; m < grid.monthCols.size(); m++) {
            YearMonth ym = grid.startYm.plusMonths(m);
            int[] mc = grid.monthCols.get(m);
            int evLeft = mc[1];
            int evRight = mc[2];
            int evW = evRight - evLeft;
            if (evW < 80) continue;
            int offset = ym.atDay(1).getDayOfWeek().getValue() - 1;
            int minCutoutW = Math.max(28, w / 65);
            int searchEnd = Math.min(evRight - Math.max(20, evW / 6), evLeft + Math.max(120, (int) (evW * 0.65)));

            for (int r = 0; r < grid.numDataRows; r++) {
                if (r % 7 != 6) continue;
                int rIdx = grid.hdrBotIdx + r;
                if (rIdx + 1 >= grid.rowLines.length) break;
                int bandY1 = grid.rowLines[rIdx] + 4;
                int bandY2 = grid.rowLines[rIdx + 1] - 4;
                if (bandY2 <= bandY1) continue;
                int[] cutoutSpan = findSundayWhiteCutoutSpan(img, evLeft + 5, searchEnd, bandY1, bandY2, minCutoutW);
                if (cutoutSpan == null) continue;
                int bestStart = cutoutSpan[0];
                int bestEnd = cutoutSpan[1];

                if (isRightSundayBandGray(img, bestEnd, evRight, bandY1, bandY2)) {
                    int checkX1 = bestStart + 6;
                    int checkX2 = bestEnd - 6;
                    int rTop = r;
                    while (rTop > offset) {
                        int yb = grid.rowLines[grid.hdrBotIdx + rTop];
                        if (hasSolidHBorder(img, yb, checkX1, checkX2, 0.72)) break;
                        rTop--;
                    }
                    int rBot = r;
                    while (rBot + 1 < Math.min(grid.numDataRows, offset + ym.lengthOfMonth() + 4)) {
                        int yb = grid.rowLines[grid.hdrBotIdx + rBot + 1];
                        if (hasSolidHBorder(img, yb, checkX1, checkX2, 0.72)) break;
                        rBot++;
                    }
                    LocalDate firstDt = null;
                    LocalDate lastDt = null;
                    for (int rr = rTop; rr <= rBot; rr++) {
                        int d = rr - offset + 1;
                        if (d >= 1 && d <= ym.lengthOfMonth()) {
                            LocalDate cur = ym.atDay(d);
                            if (firstDt == null) firstDt = cur;
                            lastDt = cur;
                        } else if (d > ym.lengthOfMonth() && m + 1 < grid.monthCols.size()) {
                            YearMonth nextYm = ym.plusMonths(1);
                            int nextDay = d - ym.lengthOfMonth();
                            if (nextDay >= 1 && nextDay <= 7) {
                                LocalDate nextDt = nextYm.atDay(nextDay);
                                if (nextDt.getDayOfWeek() == DayOfWeek.SUNDAY || greenDatesAll.contains(nextDt)) {
                                    lastDt = nextDt;
                                } else {
                                    break;
                                }
                            }
                        }
                    }
                    if (firstDt != null && lastDt != null) {
                        int cy1 = grid.rowLines[grid.hdrBotIdx + rTop] + 5;
                        int cy2 = grid.rowLines[grid.hdrBotIdx + rBot + 1] - 5;
                        String vacUrl = cropToDataUrl(img, bestStart + 2, cy1, bestEnd - 2, cy2, 90, 2.6, false);
                        String vacAltUrl = cropToDataUrl(img, bestStart + 2, cy1, bestEnd - 2, cy2, -90, 2.6, false);
                        if (vacUrl != null) {
                            crops.add(buildOcrCell(
                                    "cell_" + (++cellSeq),
                                    "VACATION",
                                    firstDt.toString(),
                                    lastDt.toString(),
                                    firstDt.getDayOfWeek().name(),
                                    vacUrl,
                                    vacAltUrl));
                        }
                    }
                }
            }
        }
        return crops;
    }

    private static boolean isCellDominantlyColor(BufferedImage img, int rx1, int ry1, int rx2, int ry2, boolean greenMode) {
        int total = 0;
        int hits = 0;
        for (int y = ry1 + 1; y <= ry2 - 1; y += 2) {
            for (int x = rx1 + 1; x <= rx2 - 1; x += 2) {
                int rgb = img.getRGB(x, y);
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                total++;
                if (greenMode) {
                    if (g > r + 12 && g > b + 12 && g > 55 && r < 205) hits++;
                } else {
                    if (r >= 175 && g >= 160 && b <= 155 && (r - b) >= 42 && (g - b) >= 35 && r >= g - 25) hits++;
                }
            }
        }
        return total > 0 && (double) hits / total > (greenMode ? 0.25 : 0.22);
    }

    private static int[] findSundayWhiteCutoutSpan(
            BufferedImage img, int xStart, int xEnd, int bandY1, int bandY2, int minCutoutW) {
        int bestStart = -1, bestEnd = -1, bestLen = 0;
        int curStart = -1;
        int stepY = Math.max(1, (bandY2 - bandY1) / 8);
        for (int x = xStart; x <= xEnd; x++) {
            int maxLum = 0;
            for (int y = bandY1; y <= bandY2; y += stepY) {
                int lum = luminance(img.getRGB(x, y));
                if (lum > maxLum) maxLum = lum;
            }
            if (maxLum > 220) {
                if (curStart < 0) curStart = x;
            } else {
                if (curStart >= 0 && (x - curStart) > bestLen) {
                    bestStart = curStart;
                    bestEnd = x - 1;
                    bestLen = x - curStart;
                }
                curStart = -1;
            }
        }
        if (curStart >= 0 && (xEnd - curStart + 1) > bestLen) {
            bestStart = curStart;
            bestEnd = xEnd;
            bestLen = xEnd - curStart + 1;
        }
        return (bestStart >= 0 && bestLen >= minCutoutW) ? new int[]{bestStart, bestEnd} : null;
    }

    private static boolean isRightSundayBandGray(BufferedImage img, int bestEnd, int evRight, int bandY1, int bandY2) {
        int grayRight = 0;
        int totR = 0;
        int midY = (bandY1 + bandY2) / 2;
        int yLo = Math.max(bandY1, midY - Math.max(3, (bandY2 - bandY1) / 4));
        int yHi = Math.min(bandY2, midY + Math.max(3, (bandY2 - bandY1) / 4));
        for (int x = Math.min(evRight - 10, bestEnd + 12); x <= evRight - 12; x++) {
            totR++;
            int a = luminance(img.getRGB(x, yLo));
            int b = luminance(img.getRGB(x, midY));
            int c = luminance(img.getRGB(x, yHi));
            int med = Math.max(Math.min(a, b), Math.min(Math.max(a, b), c));
            if (med >= 132 && med <= 212) grayRight++;
        }
        return totR > 15 && (double) grayRight / totR > 0.45;
    }

    private static String cropToDataUrl(
            BufferedImage src, int x1, int y1, int x2, int y2, int rotateDeg, double scaleFactor, boolean isWideBand) {
        int cx1 = Math.max(0, x1);
        int cy1 = Math.max(0, y1);
        int cx2 = Math.min(src.getWidth() - 1, x2);
        int cy2 = Math.min(src.getHeight() - 1, y2);
        if (cx2 - cx1 < 10 || cy2 - cy1 < 10) return null;

        // Trim black table border lines on cell edges so vertical/horizontal strokes never turn into spurious '(' or '|' glyphs
        for (int trim = 0; trim < 6 && cy2 - cy1 > 12; trim++) {
            if (isHorizontalBorderEdge(src, cy1, cx1, cx2)) cy1++; else break;
        }
        for (int trim = 0; trim < 6 && cy2 - cy1 > 12; trim++) {
            if (isHorizontalBorderEdge(src, cy2, cx1, cx2)) cy2--; else break;
        }
        for (int trim = 0; trim < 6 && cx2 - cx1 > 12; trim++) {
            if (isVerticalBorderEdge(src, cx1, cy1, cy2)) cx1++; else break;
        }
        for (int trim = 0; trim < 6 && cx2 - cx1 > 12; trim++) {
            if (isVerticalBorderEdge(src, cx2, cy1, cy2)) cx2--; else break;
        }

        int cw = cx2 - cx1 + 1;
        int ch = cy2 - cy1 + 1;
        if (cw < 8 || ch < 8) return null;

        BufferedImage sub = src.getSubimage(cx1, cy1, cw, ch);
        if (rotateDeg == 90 || rotateDeg == -90) {
            BufferedImage rot = new BufferedImage(ch, cw, BufferedImage.TYPE_INT_RGB);
            Graphics2D rg = rot.createGraphics();
            rg.setColor(Color.WHITE);
            rg.fillRect(0, 0, ch, cw);
            if (rotateDeg == 90) {
                rg.translate(ch, 0);
                rg.rotate(Math.PI / 2.0);
            } else {
                rg.translate(0, cw);
                rg.rotate(-Math.PI / 2.0);
            }
            rg.drawImage(sub, 0, 0, null);
            rg.dispose();
            sub = rot;
            cw = sub.getWidth();
            ch = sub.getHeight();
        }

        int[] hist = new int[256];
        int totalPx = cw * ch;
        int[][] rawBright = new int[ch][cw];
        for (int y = 0; y < ch; y++) {
            for (int x = 0; x < cw; x++) {
                int bright = maxChannel(sub.getRGB(x, y));
                rawBright[y][x] = bright;
                hist[Math.max(0, Math.min(255, bright))]++;
            }
        }
        int bgRef = percentileFromHist(hist, totalPx, 0.72);
        int fgRef = percentileFromHist(hist, totalPx, 0.005);
        int highRef = percentileFromHist(hist, totalPx, 0.92);
        int medRef = percentileFromHist(hist, totalPx, 0.50);
        boolean brightInkOnDarkBg = (medRef < 65 && (highRef - medRef) > (medRef - fgRef) + 35);

        BufferedImage norm = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_RGB);
        if (brightInkOnDarkBg) {
            for (int y = 0; y < ch; y++) {
                for (int x = 0; x < cw; x++) {
                    int lowB = Math.max(rawBright[y][x], medRef + 8);
                    double ratio = highRef > medRef + 15
                            ? (double) (lowB - (medRef + 8)) / Math.max(25, highRef - medRef)
                            : 0.0;
                    int v = 255 - (int) Math.round(Math.max(0.0, Math.min(1.0, ratio)) * 255.0);
                    norm.setRGB(x, y, (v << 16) | (v << 8) | v);
                }
            }
        } else {
            // Find the true dominant background paper brightness (histogram mode >= 85) so colored fills lift to white without eating dark ink anti-aliasing
            int modePaper = bgRef;
            int modeVotes = -1;
            for (int b = 85; b < 256; b++) {
                int win = (b > 0 ? hist[b - 1] : 0) + hist[b] + (b < 255 ? hist[b + 1] : 0);
                if (win > modeVotes) {
                    modeVotes = win;
                    modePaper = b;
                }
            }
            int blackPt = Math.min(72, fgRef + 22);
            int whitePt = modePaper < 210
                    ? Math.max(blackPt + 45, modePaper - 8)
                    : Math.max(blackPt + 55, Math.min(modePaper - 12, (int) Math.round(bgRef * 0.88)));
            double span = Math.max(30.0, whitePt - blackPt);
            for (int y = 0; y < ch; y++) {
                for (int x = 0; x < cw; x++) {
                    int b = rawBright[y][x];
                    int v;
                    if (b >= whitePt) {
                        v = 255;
                    } else if (b <= blackPt) {
                        v = 0;
                    } else {
                        double ratio = (b - blackPt) / span;
                        v = (int) Math.round(Math.pow(ratio, 2.2) * 255.0);
                    }
                    norm.setRGB(x, y, (v << 16) | (v << 8) | v);
                }
            }
            // Suppress horizontal/vertical grid-line residue along the outer 6px margins of norm
            int marginY = Math.min(6, ch / 6);
            for (int y = 0; y < ch; y++) {
                if (y >= marginY && y < ch - marginY) continue;
                int dk = 0;
                for (int x = 0; x < cw; x++) {
                    if ((norm.getRGB(x, y) & 255) < 190) dk++;
                }
                if (cw > 0 && (double) dk / cw > 0.30) {
                    for (int x = 0; x < cw; x++) norm.setRGB(x, y, 0xFFFFFF);
                }
            }
            int marginX = Math.min(6, cw / 12);
            for (int x = 0; x < cw; x++) {
                if (x >= marginX && x < cw - marginX) continue;
                int dk = 0;
                for (int y = 0; y < ch; y++) {
                    if ((norm.getRGB(x, y) & 255) < 190) dk++;
                }
                if (ch > 0 && (double) dk / ch > 0.38) {
                    for (int y = 0; y < ch; y++) norm.setRGB(x, y, 0xFFFFFF);
                }
            }
        }

        double effScale = isWideBand ? scaleFactor : Math.min(4.2, Math.max(scaleFactor, 88.0 / Math.max(1, ch)));
        int pad = 22;
        int outW = Math.max(28, (int) Math.round(cw * effScale)) + pad * 2;
        int outH = Math.max(28, (int) Math.round(ch * effScale)) + pad * 2;
        BufferedImage scaled = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scaled.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, outW, outH);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(norm, pad, pad, outW - pad * 2, outH - pad * 2, null);
        g.dispose();

        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(scaled, "png", baos);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (Exception e) {
            return null;
        }
    }

    private static int scoreDateColumnCandidate(BufferedImage img, int x1, int x2, int imgW) {
        int colW = x2 - x1;
        int midX1 = x1 + Math.max(4, colW / 5);
        int midX2 = Math.max(midX1, x2 - Math.max(4, colW / 5));
        int yStart = Math.max(10, (int) (img.getHeight() * 0.14));
        int yEnd = Math.min(img.getHeight() - 10, (int) (img.getHeight() * 0.90));
        int bands = 32;
        int bandH = Math.max(6, (yEnd - yStart) / bands);
        int filledBands = 0;
        int leftMarginHits = 0;
        for (int b = 0; b < bands; b++) {
            int by1 = yStart + b * bandH + 2;
            int by2 = Math.min(yEnd, by1 + bandH - 4);
            int ink = 0;
            for (int y = by1; y <= by2; y += 2) {
                for (int x = midX1; x <= midX2; x += 2) {
                    if (luminance(img.getRGB(x, y)) < 135) ink++;
                }
            }
            if (ink >= 3) filledBands++;
            int edgeInk = 0;
            for (int y = by1; y <= by2; y += 2) {
                for (int x = x1 + 3; x <= Math.min(midX1 - 1, x1 + 8); x++) {
                    if (luminance(img.getRGB(x, y)) < 135) edgeInk++;
                }
            }
            if (edgeInk >= 3) leftMarginHits++;
        }
        int idealW = Math.max(22, (int) Math.round(imgW * 0.018));
        int widthBonus = Math.max(0, 45 - Math.abs(colW - idealW));
        return filledBands * 10 + widthBonus - leftMarginHits * 15;
    }

    private static boolean isHorizontalBorderEdge(BufferedImage img, int y, int x1, int x2) {
        int tot = x2 - x1 + 1;
        if (tot <= 0) return false;
        int dk = 0;
        for (int x = x1; x <= x2; x++) {
            if (maxChannel(img.getRGB(x, y)) < 140) dk++;
        }
        return (double) dk / tot > 0.44;
    }

    private static boolean isVerticalBorderEdge(BufferedImage img, int x, int y1, int y2) {
        int tot = y2 - y1 + 1;
        if (tot <= 0) return false;
        int dk = 0;
        for (int y = y1; y <= y2; y++) {
            if (maxChannel(img.getRGB(x, y)) < 140) dk++;
        }
        return (double) dk / tot > 0.44;
    }

    private static int maxChannel(int rgb) {
        int r = (rgb >> 16) & 255;
        int g = (rgb >> 8) & 255;
        int b = rgb & 255;
        return Math.max(r, Math.max(g, b));
    }

    private static int percentileFromHist(int[] hist, int total, double q) {
        int target = (int) Math.round(total * q);
        int acc = 0;
        for (int i = 0; i < 256; i++) {
            acc += hist[i];
            if (acc >= target) return i;
        }
        return 255;
    }

    private static Map<String, Object> buildOcrCell(
            String id, String kind, String date, String endDate, String dow, String imageDataUrl, String altImageDataUrl) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("kind", kind);
        if (date != null) m.put("date", date);
        if (endDate != null) m.put("endDate", endDate);
        if (dow != null) m.put("dow", dow);
        m.put("imageDataUrl", imageDataUrl);
        if (altImageDataUrl != null) m.put("altImageDataUrl", altImageDataUrl);
        return m;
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
