package com.baylorgenetics.plugins.protocol.model;

import com.baylorgenetics.plugins.protocol.parser.ProtocolParser;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents a single protocol message parsed from a Java source file
 * annotated with the protocol message annotation.
 */
@Getter
public class MessageModel {

    public String messageName;
    public String cppStructName;
    public Integer id;
    public List<FieldModel> fields = new ArrayList<>();

    /**
     * Computed payload size in bytes (sum of field sizes, or -1 if variable).
     */
    public int getPayloadSize() {
        int total = 0;
        for (FieldModel field : fields) {
            int size = (field.isVariableLength()) ? field.maxLength :ProtocolParser.cTypeSize(field.getCppType());
            if (size < 0) {
                throw new IllegalStateException("unknown ctype! "+ field.getCppType());

            }
            total += size;
        }
        return total;
    }

    /**
     * CamelCase field name for the member variable (first char lowercased).
     */
    public String getFieldName() {
        if (cppStructName == null || cppStructName.isEmpty()) return "";
        return Character.toLowerCase(cppStructName.charAt(0)) + cppStructName.substring(1);
    }

}
