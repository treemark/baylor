package com.baylorgenetics.plugins.protocol.model;

import lombok.Getter;

/**
 * Represents a single field in a protocol message, carrying both Java-side
 * metadata and the derived C/C++ wire representation.
 */
@Getter
public class FieldModel {

    public String javaName;
    public String javaType;
    public String cppType;
    public boolean array;
    public boolean unsigned;
    public Integer order;
    public String initName;
    public String lengthExpression = "";
    /** True for byte[] or String fields — must be the last declared field. */
    public boolean variableLength;
    /** Computed C++ array capacity for the variable field (maxPayloadBytes minus fixed-field sizes). 0 for fixed fields. */
    public int variableCapacity;
    /** Maximum length for variable-length types (String). Required for String fields. -1 if not specified. */
    public int maxLength = -1;
    public String defaultValue = "0";


}
