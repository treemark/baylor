package com.baylorgenetics.plugins.protocol.parser;

import com.baylorgenetics.plugins.protocol.model.FieldModel;
import com.baylorgenetics.plugins.protocol.model.MessageModel;
import com.baylorgenetics.plugins.protocol.model.ProtocolModel;
import com.github.javaparser.ParseProblemException;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.expr.*;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.gradle.api.GradleException;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * Generic Java-source parser for protocol message definitions.
 *
 * <p>Scans a Java source tree for classes annotated with the configured message
 * annotation name and builds a {@link ProtocolModel}. Message names are derived
 * by converting the class name from CamelCase to UPPER_SNAKE_CASE — no suffix
 * is stripped; the class name is the source of truth.
 *
 * <p>This class has no coupling to any specific protocol implementation. The
 * annotation names are supplied by the caller (e.g. the Gradle plugin).
 */
@Slf4j
public class ProtocolParser {

    private final String messageAnnotationName;
    private final String fieldAnnotationName;

    /**
     * @param messageAnnotationName simple name of the class-level annotation (e.g. "ArduinoMessage")
     * @param fieldAnnotationName   simple name of the field-level annotation (e.g. "ArduinoField")
     */
    public ProtocolParser(String messageAnnotationName, String fieldAnnotationName) {
        this.messageAnnotationName = messageAnnotationName;
        this.fieldAnnotationName   = fieldAnnotationName;
    }

    /**
     * Parses the source tree under {@code sourceRoot} and returns a {@link ProtocolModel}
     * whose messages are sorted by name.
     */
    public ProtocolModel parse(File sourceRoot) {
        ProtocolModel protocol = new ProtocolModel();
        log.info("Scanning source root: " + sourceRoot);
        try (Stream<Path> paths = Files.walk(sourceRoot.toPath())) {
            paths.filter(p -> p.toString().endsWith(".java"))
                 .forEach(p -> {
                     try {
                         MessageModel msg = parseAnnotatedMessage(p.toFile());
                         if (msg != null) protocol.messages.add(msg);
                     } catch (ParseProblemException e) {
                         System.out.println("Failed to parse " + p);
                     } catch (Exception e) {
                         log.error("Failed to parse",e);
                     }
                 });
        } catch (IOException e) {
            throw new RuntimeException("Failed to scan source root: " + sourceRoot, e);
        }

        protocol.messages.sort((a, b) -> a.messageName.compareTo(b.messageName));
        return protocol;
    }

    // ── Message parsing ───────────────────────────────────────────────────────
@SneakyThrows
    private MessageModel parseAnnotatedMessage(File javaFile) {

//            System.out.println("Parsing " + javaFile);
            StaticJavaParser.getConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_8);
            CompilationUnit cu = StaticJavaParser.parse(javaFile);
            ClassOrInterfaceDeclaration clazz = cu
                    .findFirst(ClassOrInterfaceDeclaration.class,
                               c -> c.getAnnotations().stream()
                                       .anyMatch(a -> isNamed(a, messageAnnotationName)))
                    .orElse(null);
            if (clazz == null) return null;

            AnnotationExpr annotation = clazz.getAnnotations().stream()
                    .filter(a -> isNamed(a, messageAnnotationName))
                    .findFirst().orElseThrow();

            String className = clazz.getNameAsString();

            // Message name: explicit override first, then class-name conversion.
            String messageName = readStringAttribute(annotation, "messageType");
            if (messageName == null) messageName = toMessageName(className);

            // ID is required on the annotation (Java compiler enforces presence).
            Integer messageId = readIntAttribute(annotation, "id");
            if (messageId == null) {
                throw new GradleException(
                        className + ": @" + messageAnnotationName + " must declare 'id' — "
                        + "message IDs are now declared directly on the annotation.");
            }

            Integer rawCap = readIntAttribute(annotation, "maxPayloadBytes");
            Integer maxPayloadBytes = (rawCap != null && rawCap >= 0) ? rawCap : null;

            MessageModel msg = new MessageModel();
            msg.messageName      = messageName;
            msg.cppStructName    = className;
            msg.id              = messageId;

            // Collect fields (excluding static and serialVersionUID).
            clazz.getMembers().stream()
                    .filter(m -> m instanceof FieldDeclaration)
                    .map(m -> (FieldDeclaration) m)
                    .filter(f -> !f.isStatic())
                    .filter(f -> f.getVariables().stream()
                                  .noneMatch(v -> v.getNameAsString().equals("serialVersionUID")))
                    .forEach(field -> {
                        AnnotationExpr fieldAnn = field.getAnnotations().stream()
                                .filter(a -> isNamed(a, fieldAnnotationName))
                                .findFirst().orElse(null);
                        field.getVariables().forEach(variable -> {
                            String javaType = variable.getType().asString();
                            boolean isVar  = isVariableLengthType(javaType);
                            String cppBase = readStringAttribute(fieldAnn, "cType");
                            String defaultValue="0";
                            if (cppBase == null) cppBase = mapCppType(javaType);
//
                            // Read maxLength for variable-length types
                            Integer maxLen = readIntAttribute(fieldAnn, "maxLength");
                            if (isVar && maxLen == null) {
                                throw new GradleException(
                                        variable.getNameAsString() + " in " + className
                                        + ": String field requires maxLength on @ArduinoMessageField");
                            }

                            FieldModel fm = new FieldModel();
                            fm.javaName          = variable.getNameAsString() +( isVar ? "["+maxLen+"]" : "");
                            fm.initName          = variable.getNameAsString() +( isVar ? "[0]" : "");

                            fm.javaType          = javaType ;
                            fm.defaultValue      = (isVar )? "' '" : "0";
                            fm.cppType           = cppBase.replace("[]", "");
                            fm.array             = variable.getType().isArrayType() || isVar;
                            fm.unsigned          = readBooleanAttribute(fieldAnn, "unsigned", false);
                            fm.lengthExpression  = readStringAttribute(fieldAnn, "lengthExpression") != null
                                                  ? readStringAttribute(fieldAnn, "lengthExpression") : "";
                            fm.variableLength    = isVar;
                            fm.variableCapacity  = 0;
                            fm.maxLength        = maxLen != null ? maxLen : -1;
                            msg.fields.add(fm);
                        });
                    });

            return msg;


    }


    // ── Annotation attribute readers ──────────────────────────────────────────

    private static boolean isNamed(AnnotationExpr expr, String simpleName) {
        return expr.getNameAsString().equals(simpleName)
                || expr.getNameAsString().endsWith("." + simpleName);
    }

    private static String readStringAttribute(AnnotationExpr annotation, String name) {
        if (!(annotation instanceof NormalAnnotationExpr)) return null;
        return ((NormalAnnotationExpr) annotation).getPairs().stream()
                .filter(p -> p.getNameAsString().equals(name))
                .filter(p -> p.getValue() instanceof StringLiteralExpr)
                .map(p -> ((StringLiteralExpr) p.getValue()).asString())
                .findFirst().orElse(null);
    }

    private static Integer readIntAttribute(AnnotationExpr annotation, String name) {
        if (!(annotation instanceof NormalAnnotationExpr)) return null;
        return ((NormalAnnotationExpr) annotation).getPairs().stream()
                .filter(p -> p.getNameAsString().equals(name))
                .filter(p -> p.getValue() instanceof IntegerLiteralExpr)
                .map(p -> parseIntegerLiteral((IntegerLiteralExpr) p.getValue()))
                .findFirst().orElse(null);
    }

    private static boolean readBooleanAttribute(AnnotationExpr annotation, String name, boolean defaultValue) {
        if (!(annotation instanceof NormalAnnotationExpr)) return defaultValue;
        return ((NormalAnnotationExpr) annotation).getPairs().stream()
                .filter(p -> p.getNameAsString().equals(name))
                .filter(p -> p.getValue() instanceof BooleanLiteralExpr)
                .map(p -> ((BooleanLiteralExpr) p.getValue()).getValue())
                .findFirst().orElse(defaultValue);
    }

    // ── Static helpers ────────────────────────────────────────────────────────

    /** Converts CamelCase to UPPER_SNAKE_CASE. */
    public static String toMessageName(String className) {
        return className.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase();
    }

    private static Integer parseIntegerLiteral(IntegerLiteralExpr expr) {
        String raw = expr.getValue().replace("_", "");
        if (raw.endsWith("l") || raw.endsWith("L")) raw = raw.substring(0, raw.length() - 1);
        return Integer.decode(raw);
    }

    private static String formatHexLiteral(Integer value) {
        if (value == null) throw new IllegalStateException("Message id cannot be null");
        return String.format("0x%X", value);
    }

    private static String mapCppType(String javaType) {
        switch (javaType) {
            case "float":  return "float";
            case "double": return "double";
            case "byte":   return "int8_t";
            case "short":  return "int16_t";
            case "int":    return "int32_t";
            case "long":   return "int64_t";
            case "byte[]": return "uint8_t";   // capacity suffix added by template
            case "String": return "char";   // variable-length string, requires maxLength
            default:       return javaType;
        }
    }

    private static boolean isVariableLengthType(String javaType) {
        return "byte[]".equals(javaType) || "String".equals(javaType);
    }

    /** Wire byte size for a C type, or -1 for unknown types. */
    public static int cTypeSize(String cType) {
        switch (cType) {
            case "int8_t": case "uint8_t": case "char": case "bool": return 1;
            case "int16_t": case "uint16_t": return 2;
            case "int32_t": case "uint32_t": case "float": return 4;
            case "int64_t": case "uint64_t": case "double": return 8;
            default: return -1;
        }
    }
}
