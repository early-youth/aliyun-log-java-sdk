package com.aliyun.openservices.log.common;

import java.io.Serializable;
import java.util.List;

/** Logical GraphStore schema; physical IDs, roles and versions remain service owned. */
public class GraphStoreEndpoint implements Serializable {
    private static final long serialVersionUID = 1L;
    /** Ordered source or target label field names; cardinality is validated by the service. */
    private List<String> label;
    /** Required source or target ID field name. */
    private String id;

    public GraphStoreEndpoint() { }

    public GraphStoreEndpoint(List<String> label, String id) {
        this.label = label;
        this.id = id;
    }

    /** Ordered source or target label field names; cardinality is validated by the service. */
    public List<String> getLabel() { return label; }
    public void setLabel(List<String> label) { this.label = label; }

    /** Required source or target ID field name. */
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
}
