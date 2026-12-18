package com.petlifecycle.business;

import java.io.IOException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * 업체 가입 서류(사업자등록증). 공공데이터 목록에 없는 동물병원이 가입할 때 올리고, 운영자가 가입 심사에서 본다.
 * 파일 이름의 확장자를 믿지 않고 내용 앞부분(매직 넘버)으로 jpg·png·pdf인지 확인한다.
 */
public final class BusinessDocuments {

    public static final long MAX_BYTES = 5L * 1024 * 1024;

    private BusinessDocuments() {}

    /** 받을 수 없는 파일(형식이 다르거나, 비었거나, 너무 큼) */
    public static class InvalidDocument extends RuntimeException {}

    /** 검사를 마친 파일 */
    public record Document(String fileName, String contentType, byte[] data) {}

    public static Document read(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() > MAX_BYTES) throw new InvalidDocument();
        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException exception) {
            throw new InvalidDocument();
        }
        var contentType = detect(data);
        if (contentType == null) throw new InvalidDocument();
        var name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().strip();
        name = name.replaceAll("[\\\\/\\p{Cntrl}]", "_");
        if (name.isEmpty()) name = "사업자등록증";
        if (name.length() > 200) name = name.substring(name.length() - 200);
        return new Document(name, contentType, data);
    }

    public static void save(JdbcTemplate database, String businessNumber, Document document) {
        database.update("""
                INSERT INTO business_documents (business_number, file_name, content_type, size_bytes, data, uploaded_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, businessNumber, document.fileName(), document.contentType(), document.data().length,
                document.data(), Timestamp.from(Instant.now()));
    }

    private static String detect(byte[] data) {
        if (starts(data, 0xFF, 0xD8, 0xFF)) return "image/jpeg";
        if (starts(data, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) return "image/png";
        if (starts(data, '%', 'P', 'D', 'F', '-')) return "application/pdf";
        return null;
    }

    private static boolean starts(byte[] data, int... prefix) {
        if (data.length < prefix.length) return false;
        var head = Arrays.copyOf(data, prefix.length);
        for (var i = 0; i < prefix.length; i++) {
            if ((head[i] & 0xFF) != prefix[i]) return false;
        }
        return true;
    }
}
