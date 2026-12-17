package com.fecos.common;

import com.opencsv.CSVReader;
import org.apache.poi.ss.usermodel.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/** Reads a CSV or XLSX upload into rows of string cells. Header row included. */
public final class BulkFileReader {

    private BulkFileReader() {}

    public static List<String[]> read(MultipartFile file) throws Exception {
        String name = file.getOriginalFilename();
        boolean xlsx = name != null && (name.toLowerCase().endsWith(".xlsx") || name.toLowerCase().endsWith(".xls"));
        return xlsx ? readExcel(file) : readCsv(file);
    }

    private static List<String[]> readCsv(MultipartFile file) throws Exception {
        try (var reader = new CSVReader(new InputStreamReader(file.getInputStream()))) {
            return reader.readAll();
        }
    }

    private static List<String[]> readExcel(MultipartFile file) throws Exception {
        List<String[]> rows = new ArrayList<>();
        var fmt = new DataFormatter();
        try (Workbook wb = WorkbookFactory.create(file.getInputStream())) {
            Sheet sheet = wb.getSheetAt(0);
            int lastCol = 0;
            for (Row row : sheet) lastCol = Math.max(lastCol, row.getLastCellNum());
            for (Row row : sheet) {
                String[] cells = new String[lastCol];
                for (int c = 0; c < lastCol; c++) {
                    Cell cell = row.getCell(c, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                    cells[c] = cell == null ? "" : fmt.formatCellValue(cell).trim();
                }
                rows.add(cells);
            }
        }
        return rows;
    }
}
