package com.aliyun.openservices.log.common;

import java.io.Serializable;
import java.util.List;

/** Logical labels exposed by CollectionSchema Get and List. Endpoints apply only to edges. */
public class GraphStoreCollectionGraph implements Serializable {
    private static final long serialVersionUID = 1L;

    /** Vertex: List<String> of ordered components. Edge: String relation label. */
    private Object label;
    private List<String> sourceLabel;
    private List<String> targetLabel;

    public Object getLabel() { return label; }
    public void setLabel(Object label) { this.label = label; }

    public List<String> getSourceLabel() { return sourceLabel; }
    public void setSourceLabel(List<String> sourceLabel) { this.sourceLabel = sourceLabel; }

    public List<String> getTargetLabel() { return targetLabel; }
    public void setTargetLabel(List<String> targetLabel) { this.targetLabel = targetLabel; }
}
