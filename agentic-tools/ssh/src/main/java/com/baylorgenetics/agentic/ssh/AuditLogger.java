package com.baylorgenetics.agentic.ssh;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;

/** Appends one JSONL row per ssh_exec to {@code <auditDir>/ssh-yyyyMMdd.jsonl} (UTC). */
@Slf4j
public final class AuditLogger {

    private static final DateTimeFormatter TS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private final ObjectMapper mapper;
    private final Path auditDir;

    public AuditLogger(ObjectMapper mapper, Path auditDir) {
        this.mapper = mapper;
        this.auditDir = auditDir;
    }

    public void record(Map<String, Object> rec) {
        try {
            if (!Files.isDirectory(auditDir)) {
                Files.createDirectories(auditDir);
            }
            Instant now = Instant.now();
            Path file = auditDir.resolve("ssh-" + DAY.format(now) + ".jsonl");
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("ts", TS.format(now));
            row.putAll(rec);
            Files.writeString(file, mapper.writeValueAsString(row) + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException | RuntimeException e) {
            log.warn("audit write failed: {}", e.toString());
        }
    }
}
