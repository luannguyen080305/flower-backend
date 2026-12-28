package flower_backend.service;

import flower_backend.dto.ReportDtos.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class StyledExcelReportBuilder {

    private final List<String> rowsXml = new ArrayList<>();
    private final List<String> merges = new ArrayList<>();
    private int currentRow = 0;

    public static byte[] build(ComprehensiveReportResponse r, String operatorName) {
        StyledExcelReportBuilder b = new StyledExcelReportBuilder();
        DateTimeFormatter dFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");

        // 1. BANNER TIÊU ĐỀ CHÍNH (Gộp A1:H1 & A2:H2)
        b.addMergedBannerRow(
                "BÁO CÁO KINH DOANH & TÀI CHÍNH – DO FLORIST",
                8,
                1,
                30
        );
        b.addMergedBannerRow(
                "Kỳ báo cáo: " + r.getStartDate().format(dFmt) + " – " + r.getEndDate().format(dFmt)
                        + "   |   Đối chiếu kỳ trước: " + r.getPrevStartDate().format(dFmt) + " – " + r.getPrevEndDate().format(dFmt)
                        + "   |   Người xuất: " + operatorName,
                8,
                2,
                22
        );
        b.addBlankRow();

        // 2. PHÂN MỤC I: TỔNG HỢP TÀI CHÍNH & LỢI NHUẬN
        b.addSectionHeader("I. TỔNG HỢP TÀI CHÍNH & LỢI NHUẬN", 8);
        b.addHeaderRow(List.of("Chỉ tiêu tài chính", "Giá trị (VNĐ)", "So với kỳ trước", "Ghi chú nghiệp vụ"), 8);

        FinancialSummaryDto fin = r.getFinancial();
        b.addFinanceRow("Doanh thu gộp (Gross Revenue)", fin.getGrossRevenue(), fin.getGrossRevenueGrowthPct(),
                "Tổng tiền hàng + phí giao trước giảm giá", false, false);
        b.addFinanceRow("Tiền thực nhận (Actual Collected)", fin.getActualCollected(), fin.getActualCollectedGrowthPct(),
                "Tiền đã thu thực tế qua VietQR / SePay / COD", false, false);
        b.addFinanceRow("Doanh thu thuần (Net Revenue)", fin.getNetRevenue(), fin.getNetRevenueGrowthPct(),
                "Doanh thu gộp trừ Giảm giá & Hoàn tiền", false, false);
        b.addFinanceRow("Lợi nhuận ròng (Net Profit)", fin.getNetProfit(), fin.getNetProfitGrowthPct(),
                "Biên lợi nhuận: " + fin.getProfitMarginPercent() + "% (Sau giá vốn & phí giao)", true, false);
        b.addFinanceRow("Chi phí nguyên liệu (COGS)", fin.getMaterialCost(), null,
                fin.isMaterialCostEstimated() ? "Ước tính theo định mức 40% tiền hàng" : "Tổng hợp từ phiếu chi nhập hoa & phụ kiện", false, true);
        b.addFinanceRow("Chi phí giao hàng vận chuyển", fin.getShippingCost(), null,
                "Tổng phí ship phát sinh trong kỳ", false, true);
        b.addFinanceRow("Giảm giá / Khuyến mãi Voucher", fin.getDiscountCost(), null,
                "Tổng giá trị mã giảm giá đã áp dụng", false, true);
        b.addFinanceRow("Hoàn tiền khách hàng (Refund)", fin.getRefundCost(), null,
                "Các khoản hoàn trả qua quy trình kiểm soát", false, true);
        b.addBlankRow();

        // 3. PHÂN MỤC II: CHỈ SỐ VẬN HÀNH & KHÁCH HÀNG
        b.addSectionHeader("II. CHỈ SỐ VẬN HÀNH ĐƠN HÀNG & KHÁCH HÀNG", 8);
        b.addHeaderRow(List.of("Chỉ tiêu vận hành & khách hàng", "Số lượng / Tỷ lệ", "Tăng trưởng", "Đánh giá"), 8);

        OperationalSummaryDto ops = r.getOperations();
        CustomerSegmentSummaryDto cust = r.getCustomers();

        b.addMetricIntRow("Tổng số đơn hàng phát sinh", ops.getTotalOrders(), null, "Bao gồm tất cả trạng thái trong kỳ");
        b.addMetricIntRow("Đơn hàng thành công", ops.getSuccessOrders(), fin.getSuccessOrdersGrowthPct(), "Đơn đã giao hoặc đã thanh toán");
        b.addMetricIntRow("Đơn hàng đã hủy", ops.getCancelledOrders(), null, "Tỷ lệ hủy đơn: " + ops.getCancellationRatePercent() + "%");
        b.addMetricPercentRow("Tỷ lệ hoàn thành đúng giờ", ops.getOnTimeDeliveryRatePercent(), "Đạt cam kết khung giờ giao hoa");
        b.addMetricIntRow("Khách hàng mới", cust.getNewCustomers(), null, "Khách đặt đơn đầu tiên trong kỳ");
        b.addMetricIntRow("Khách hàng quay lại", cust.getReturningCustomers(), null, "Khách mua lặp lại nhiều lần");
        b.addMetricIntRow("Khách hàng VIP", cust.getVipCustomers(), null, "Chi tiêu tích lũy ≥ 3.000.000đ hoặc ≥ 3 đơn");
        b.addBlankRow();

        // 4. PHÂN MỤC III: DOANH THU & LỢI NHUẬN THEO THỜI GIAN
        b.addSectionHeader("III. DOANH THU & LỢI NHUẬN THEO THỜI GIAN", 8);
        b.addHeaderRow(List.of(
                "Thời gian",
                "Tổng đơn",
                "Đơn thành công",
                "Đơn hủy",
                "Doanh thu gộp",
                "Tiền thực nhận",
                "Doanh thu thuần",
                "Lợi nhuận ròng"
        ), 8);

        for (TimeSeriesPointDto pt : r.getTimeSeries()) {
            b.addTimeSeriesRow(pt);
        }
        b.addBlankRow();

        // 5. PHÂN MỤC IV: TOP SẢN PHẨM BÁN CHẠY
        b.addSectionHeader("IV. TOP SẢN PHẨM BÁN CHẠY", 8);
        b.addHeaderRow(List.of(
                "Tên sản phẩm",
                "Danh mục",
                "Số lượng bán",
                "Số đơn",
                "Doanh thu gộp",
                "Tỷ trọng doanh thu"
        ), 8);

        for (TopProductRowDto tp : r.getTopProducts()) {
            b.addTopProductRow(tp);
        }
        if (r.getTopProducts().isEmpty()) {
            b.addEmptyNoticeRow("Chưa có dữ liệu sản phẩm bán ra trong kỳ báo cáo này.", 8);
        }
        b.addBlankRow();

        // 6. PHÂN MỤC V: DOANH THU THEO DANH MỤC
        b.addSectionHeader("V. DOANH THU THEO DANH MỤC", 8);
        b.addHeaderRow(List.of(
                "Danh mục sản phẩm",
                "Số lượng bán",
                "Số đơn hàng",
                "Doanh thu gộp",
                "Tỷ trọng doanh thu"
        ), 8);

        for (CategoryRevenueRowDto cat : r.getCategoryRevenues()) {
            b.addCategoryRow(cat);
        }
        if (r.getCategoryRevenues().isEmpty()) {
            b.addEmptyNoticeRow("Chưa có dữ liệu doanh thu theo danh mục trong kỳ này.", 8);
        }

        return b.toXlsxBytes();
    }

    // ==================== ROW BUILDERS ====================

    private void addBlankRow() {
        currentRow++;
        rowsXml.add("<row r=\"" + currentRow + "\" ht=\"12\" customHeight=\"1\"/>");
    }

    private void addMergedBannerRow(String text, int totalCols, int styleIdx, int height) {
        currentRow++;
        StringBuilder sb = new StringBuilder();
        sb.append("<row r=\"").append(currentRow).append("\" ht=\"").append(height).append("\" customHeight=\"1\">");
        sb.append(stringCell(colName(1) + currentRow, text, styleIdx));
        for (int c = 2; c <= totalCols; c++) {
            sb.append(stringCell(colName(c) + currentRow, "", styleIdx));
        }
        sb.append("</row>");
        rowsXml.add(sb.toString());
        merges.add("A" + currentRow + ":" + colName(totalCols) + currentRow);
    }

    private void addSectionHeader(String title, int totalCols) {
        currentRow++;
        StringBuilder sb = new StringBuilder();
        sb.append("<row r=\"").append(currentRow).append("\" ht=\"24\" customHeight=\"1\">");
        sb.append(stringCell("A" + currentRow, title, 3));
        for (int c = 2; c <= totalCols; c++) {
            sb.append(stringCell(colName(c) + currentRow, "", 3));
        }
        sb.append("</row>");
        rowsXml.add(sb.toString());
        merges.add("A" + currentRow + ":" + colName(totalCols) + currentRow);
    }

    private void addHeaderRow(List<String> headers, int totalCols) {
        currentRow++;
        StringBuilder sb = new StringBuilder();
        sb.append("<row r=\"").append(currentRow).append("\" ht=\"24\" customHeight=\"1\">");
        for (int i = 0; i < headers.size(); i++) {
            int style = (i == 0 || i == headers.size() - 1 && headers.size() <= 4) ? 4 : 5;
            if (headers.size() == 8 && i == 0) style = 4;
            sb.append(stringCell(colName(i + 1) + currentRow, headers.get(i), style));
        }
        if (headers.size() < totalCols) {
            sb.append(stringCell(colName(headers.size()) + currentRow, headers.get(headers.size() - 1), 4));
            for (int c = headers.size() + 1; c <= totalCols; c++) {
                sb.append(stringCell(colName(c) + currentRow, "", 4));
            }
            merges.add(colName(headers.size()) + currentRow + ":" + colName(totalCols) + currentRow);
        }
        sb.append("</row>");
        rowsXml.add(sb.toString());
    }

    private void addFinanceRow(
            String label,
            BigDecimal amount,
            Double growthPct,
            String note,
            boolean isProfitHighlight,
            boolean isCost
    ) {
        currentRow++;
        int lblStyle = isProfitHighlight ? 11 : 7;
        int valStyle = isProfitHighlight ? 12 : (isCost ? 13 : 9);
        int noteStyle = isProfitHighlight ? 11 : 6;

        StringBuilder sb = new StringBuilder();
        sb.append("<row r=\"").append(currentRow).append("\" ht=\"21\" customHeight=\"1\">");
        sb.append(stringCell("A" + currentRow, label, lblStyle));
        sb.append(numberCell("B" + currentRow, amount != null ? amount.doubleValue() : 0.0, valStyle));
        if (growthPct != null) {
            sb.append(numberCell("C" + currentRow, growthPct, 10));
        } else {
            sb.append(stringCell("C" + currentRow, "—", 6));
        }
        sb.append(stringCell("D" + currentRow, note, noteStyle));
        for (int c = 5; c <= 8; c++) {
            sb.append(stringCell(colName(c) + currentRow, "", noteStyle));
        }
        sb.append("</row>");
        rowsXml.add(sb.toString());
        merges.add("D" + currentRow + ":H" + currentRow);
    }

    private void addMetricIntRow(String label, int value, Double growthPct, String note) {
        currentRow++;
        StringBuilder sb = new StringBuilder();
        sb.append("<row r=\"").append(currentRow).append("\" ht=\"20\" customHeight=\"1\">");
        sb.append(stringCell("A" + currentRow, label, 7));
        sb.append(numberCell("B" + currentRow, value, 8));
        if (growthPct != null) {
            sb.append(numberCell("C" + currentRow, growthPct, 10));
        } else {
            sb.append(stringCell("C" + currentRow, "—", 6));
        }
        sb.append(stringCell("D" + currentRow, note, 6));
        for (int c = 5; c <= 8; c++) {
            sb.append(stringCell(colName(c) + currentRow, "", 6));
        }
        sb.append("</row>");
        rowsXml.add(sb.toString());
        merges.add("D" + currentRow + ":H" + currentRow);
    }

    private void addMetricPercentRow(String label, double pct, String note) {
        currentRow++;
        StringBuilder sb = new StringBuilder();
        sb.append("<row r=\"").append(currentRow).append("\" ht=\"20\" customHeight=\"1\">");
        sb.append(stringCell("A" + currentRow, label, 7));
        sb.append(numberCell("B" + currentRow, pct, 10));
        sb.append(stringCell("C" + currentRow, "—", 6));
        sb.append(stringCell("D" + currentRow, note, 6));
        for (int c = 5; c <= 8; c++) {
            sb.append(stringCell(colName(c) + currentRow, "", 6));
        }
        sb.append("</row>");
        rowsXml.add(sb.toString());
        merges.add("D" + currentRow + ":H" + currentRow);
    }

    private void addTimeSeriesRow(TimeSeriesPointDto pt) {
        currentRow++;
        StringBuilder sb = new StringBuilder();
        sb.append("<row r=\"").append(currentRow).append("\" ht=\"20\" customHeight=\"1\">");
        sb.append(stringCell("A" + currentRow, pt.getLabel(), 7));
        sb.append(numberCell("B" + currentRow, pt.getTotalOrders(), 8));
        sb.append(numberCell("C" + currentRow, pt.getSuccessOrders(), 8));
        sb.append(numberCell("D" + currentRow, pt.getCancelledOrders(), 8));
        sb.append(numberCell("E" + currentRow, val(pt.getGrossRevenue()), 9));
        sb.append(numberCell("F" + currentRow, val(pt.getActualCollected()), 9));
        sb.append(numberCell("G" + currentRow, val(pt.getNetRevenue()), 9));
        sb.append(numberCell("H" + currentRow, val(pt.getNetProfit()), 12));
        sb.append("</row>");
        rowsXml.add(sb.toString());
    }

    private void addTopProductRow(TopProductRowDto tp) {
        currentRow++;
        StringBuilder sb = new StringBuilder();
        sb.append("<row r=\"").append(currentRow).append("\" ht=\"20\" customHeight=\"1\">");
        sb.append(stringCell("A" + currentRow, tp.getProductName(), 7));
        sb.append(stringCell("B" + currentRow, tp.getCategoryName(), 6));
        sb.append(numberCell("C" + currentRow, tp.getQuantitySold(), 8));
        sb.append(numberCell("D" + currentRow, tp.getOrderCount(), 8));
        sb.append(numberCell("E" + currentRow, val(tp.getGrossRevenue()), 9));
        sb.append(numberCell("F" + currentRow, tp.getRevenueSharePercent(), 10));
        sb.append(stringCell("G" + currentRow, "", 6));
        sb.append(stringCell("H" + currentRow, "", 6));
        sb.append("</row>");
        rowsXml.add(sb.toString());
        merges.add("F" + currentRow + ":H" + currentRow);
    }

    private void addCategoryRow(CategoryRevenueRowDto cat) {
        currentRow++;
        StringBuilder sb = new StringBuilder();
        sb.append("<row r=\"").append(currentRow).append("\" ht=\"20\" customHeight=\"1\">");
        sb.append(stringCell("A" + currentRow, cat.getCategoryName(), 7));
        sb.append(numberCell("B" + currentRow, cat.getQuantitySold(), 8));
        sb.append(numberCell("C" + currentRow, cat.getOrderCount(), 8));
        sb.append(numberCell("D" + currentRow, val(cat.getGrossRevenue()), 9));
        sb.append(numberCell("E" + currentRow, cat.getRevenueSharePercent(), 10));
        for (int c = 6; c <= 8; c++) {
            sb.append(stringCell(colName(c) + currentRow, "", 6));
        }
        sb.append("</row>");
        rowsXml.add(sb.toString());
        merges.add("E" + currentRow + ":H" + currentRow);
    }

    private void addEmptyNoticeRow(String msg, int totalCols) {
        currentRow++;
        StringBuilder sb = new StringBuilder();
        sb.append("<row r=\"").append(currentRow).append("\" ht=\"20\" customHeight=\"1\">");
        sb.append(stringCell("A" + currentRow, msg, 6));
        for (int c = 2; c <= totalCols; c++) {
            sb.append(stringCell(colName(c) + currentRow, "", 6));
        }
        sb.append("</row>");
        rowsXml.add(sb.toString());
        merges.add("A" + currentRow + ":" + colName(totalCols) + currentRow);
    }

    // ==================== OOXML PACKAGE GENERATOR ====================

    private byte[] toXlsxBytes() {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {

            writeEntry(zos, "[Content_Types].xml", contentTypesXml());
            writeEntry(zos, "_rels/.rels", rootRelsXml());
            writeEntry(zos, "xl/workbook.xml", workbookXml());
            writeEntry(zos, "xl/_rels/workbook.xml.rels", workbookRelsXml());
            writeEntry(zos, "xl/styles.xml", stylesXml());
            writeEntry(zos, "xl/worksheets/sheet1.xml", worksheetXml());

            zos.finish();
            return baos.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException("Không thể tạo file Excel báo cáo", e);
        }
    }

    private void writeEntry(ZipOutputStream zos, String path, String content) throws IOException {
        ZipEntry entry = new ZipEntry(path);
        zos.putNextEntry(entry);
        zos.write(content.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    private String contentTypesXml() {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
                </Types>
                """;
    }

    private String rootRelsXml() {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                </Relationships>
                """;
    }

    private String workbookXml() {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                          xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets>
                    <sheet name="Bao Cao Do Florist" sheetId="1" r:id="rId1"/>
                  </sheets>
                </workbook>
                """;
    }

    private String workbookRelsXml() {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
                </Relationships>
                """;
    }

    private String stylesXml() {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <numFmts count="3">
                    <numFmt numFmtId="164" formatCode="#,##0 &quot;₫&quot;"/>
                    <numFmt numFmtId="165" formatCode="0.0&quot;%&quot;"/>
                    <numFmt numFmtId="166" formatCode="#,##0"/>
                  </numFmts>
                  <fonts count="7">
                    <font><sz val="11"/><color rgb="FF3B3922"/><name val="Calibri"/></font>
                    <font><b/><sz val="14"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
                    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
                    <font><b/><sz val="11"/><color rgb="FF3B3922"/><name val="Calibri"/></font>
                    <font><b/><sz val="11"/><color rgb="FF166534"/><name val="Calibri"/></font>
                    <font><b/><sz val="11"/><color rgb="FF9F1239"/><name val="Calibri"/></font>
                    <font><i/><sz val="10"/><color rgb="FF6E6B4B"/><name val="Calibri"/></font>
                  </fonts>
                  <fills count="6">
                    <fill><patternFill patternType="none"/></fill>
                    <fill><patternFill patternType="gray125"/></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FF585535"/><bgColor indexed="64"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFEFE7DA"/><bgColor indexed="64"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFFCF9F4"/><bgColor indexed="64"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFECFDF5"/><bgColor indexed="64"/></patternFill></fill>
                  </fills>
                  <borders count="3">
                    <border><left/><right/><top/><bottom/><diagonal/></border>
                    <border>
                      <left style="thin"><color rgb="FFD6CCB9"/></left>
                      <right style="thin"><color rgb="FFD6CCB9"/></right>
                      <top style="thin"><color rgb="FFD6CCB9"/></top>
                      <bottom style="thin"><color rgb="FFD6CCB9"/></bottom>
                      <diagonal/>
                    </border>
                    <border>
                      <left style="thin"><color rgb="FF8C8665"/></left>
                      <right style="thin"><color rgb="FF8C8665"/></right>
                      <top style="thin"><color rgb="FF8C8665"/></top>
                      <bottom style="medium"><color rgb="FF585535"/></bottom>
                      <diagonal/>
                    </border>
                  </borders>
                  <cellStyleXfs count="1">
                    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
                  </cellStyleXfs>
                  <cellXfs count="14">
                    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
                    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="6" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="3" fillId="3" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="2" fillId="2" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="2" fillId="2" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="0" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="3" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                    <xf numFmtId="166" fontId="0" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="164" fontId="3" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="165" fontId="3" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="4" fillId="5" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                    <xf numFmtId="164" fontId="4" fillId="5" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="164" fontId="5" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                  </cellXfs>
                </styleSheet>
                """;
    }

    private String worksheetXml() {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n");
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">\n");
        // Độ rộng từng cột căn chỉnh rộng rãi để không bao giờ bị cắt chữ
        sb.append("  <cols>\n");
        sb.append("    <col min=\"1\" max=\"1\" width=\"40\" customWidth=\"1\"/>\n");
        sb.append("    <col min=\"2\" max=\"2\" width=\"22\" customWidth=\"1\"/>\n");
        sb.append("    <col min=\"3\" max=\"3\" width=\"19\" customWidth=\"1\"/>\n");
        sb.append("    <col min=\"4\" max=\"4\" width=\"19\" customWidth=\"1\"/>\n");
        sb.append("    <col min=\"5\" max=\"8\" width=\"22\" customWidth=\"1\"/>\n");
        sb.append("  </cols>\n");
        sb.append("  <sheetData>\n");
        for (String row : rowsXml) {
            sb.append("    ").append(row).append('\n');
        }
        sb.append("  </sheetData>\n");
        if (!merges.isEmpty()) {
            sb.append("  <mergeCells count=\"").append(merges.size()).append("\">\n");
            for (String m : merges) {
                sb.append("    <mergeCell ref=\"").append(m).append("\"/>\n");
            }
            sb.append("  </mergeCells>\n");
        }
        sb.append("</worksheet>");
        return sb.toString();
    }

    private String stringCell(String ref, String value, int styleIdx) {
        return "<c r=\"" + ref + "\" s=\"" + styleIdx + "\" t=\"inlineStr\"><is><t>" + escapeXml(value) + "</t></is></c>";
    }

    private String numberCell(String ref, double value, int styleIdx) {
        return "<c r=\"" + ref + "\" s=\"" + styleIdx + "\"><v>" + value + "</v></c>";
    }

    private double val(BigDecimal bd) {
        return bd != null ? bd.doubleValue() : 0.0;
    }

    private String colName(int colIndex) {
        return String.valueOf((char) ('A' + colIndex - 1));
    }

    private String escapeXml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}