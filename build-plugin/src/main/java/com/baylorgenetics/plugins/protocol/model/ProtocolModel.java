package com.baylorgenetics.plugins.protocol.model;

import lombok.Getter;

import java.util.ArrayList;
import java.util.List;

/**
 * Top-level container for all messages parsed from a protocol source tree.
 */
@Getter
public class ProtocolModel {

    public List<MessageModel> messages = new ArrayList<>();

    /** C++ namespace, e.g. "baylorgenetics" */
    public String namespace = "";

    /** Header guard name, e.g. "BAYLORGENETICS" */
    public String guardName = "";

}
