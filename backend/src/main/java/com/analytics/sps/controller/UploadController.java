package com.analytics.sps.controller;

import com.analytics.sps.dto.CsvUploadResultDto;
import com.analytics.sps.exception.CsvValidationException;
import com.analytics.sps.service.CsvIngestService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Locale;

/** FACULTY / ADMIN only - enforced in SecurityConfig. */
@RestController
@RequestMapping("/api/upload")
public class UploadController {

    private final CsvIngestService csvIngestService;

    public UploadController(CsvIngestService csvIngestService) {
        this.csvIngestService = csvIngestService;
    }

    @PostMapping("/students")
    public CsvUploadResultDto students(@RequestParam("file") MultipartFile file) {
        return csvIngestService.ingestStudents(checked(file));
    }

    @PostMapping("/marks")
    public CsvUploadResultDto marks(@RequestParam("file") MultipartFile file) {
        return csvIngestService.ingestMarks(checked(file));
    }

    @PostMapping("/attendance")
    public CsvUploadResultDto attendance(@RequestParam("file") MultipartFile file) {
        return csvIngestService.ingestAttendance(checked(file));
    }

    private static MultipartFile checked(MultipartFile file) {
        if (file.isEmpty()) {
            throw new CsvValidationException("The uploaded file is empty", List.of());
        }
        String original = file.getOriginalFilename();
        String name = original == null ? "" : original;
        if (!name.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            throw new CsvValidationException("Please upload a .csv file (got \"" + name + "\")", List.of());
        }
        return file;
    }
}
