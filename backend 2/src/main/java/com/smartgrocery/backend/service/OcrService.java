package com.smartgrocery.backend.service;

import net.sourceforge.tess4j.Tesseract;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.nio.file.Files;

@Service
public class OcrService {

    public String extractText(MultipartFile file) throws Exception {
        System.out.println("extractText called with file: " + (file != null ? file.getOriginalFilename() : "null"));
        File tempFile = null;
        try {
            System.out.println("Creating temp file...");
            tempFile = File.createTempFile("receipt-", file.getOriginalFilename());
            System.out.println("Temp file created: " + tempFile.getAbsolutePath());
            file.transferTo(tempFile);
            System.out.println("File transferred to temp file.");
            System.out.println("Temp file exists: " + tempFile.exists() + ", size: " + tempFile.length());

            Tesseract tesseract = new Tesseract();
            tesseract.setDatapath("/usr/share/tesseract-ocr/5/tessdata");
            System.out.println("Starting OCR...");
            String result = tesseract.doOCR(tempFile);
            System.out.println("OCR completed.");
            Files.deleteIfExists(tempFile.toPath());
            return result;
        } catch (Exception e) {
            System.out.println("Exception in extractText: " + e.getMessage());
            e.printStackTrace();
            if (tempFile != null) Files.deleteIfExists(tempFile.toPath());
            throw e;
        }
    }
}
