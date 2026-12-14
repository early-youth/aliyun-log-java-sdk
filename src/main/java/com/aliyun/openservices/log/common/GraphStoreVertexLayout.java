package com.aliyun.openservices.log.common;

import com.alibaba.fastjson.annotation.JSONField;
import java.io.Serializable;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Logical GraphStore schema; physical IDs, roles and versions remain service owned. */
public class GraphStoreVertexLayout implements Serializable {
    private static final long serialVersionUID = 1L;
    /** Ordered vertex label field names; cardinality is validated by the service. */
    private List<String> label;
    /** Required vertex ID field name. */
    private String id;
    @JSONField(name = "ck")
    private List<String> ck;
    @JSONField(name = "pk")
    private List<String> pk;
    @JSONField(name = "routeKey")
    private List<String> routeKey;
    /** Optional typed key index configuration; null omits the field. */
    private Map<String, GraphStoreIndexConfig> keyIndexConfigs;

    public GraphStoreVertexLayout() { }

    public GraphStoreVertexLayout(List<String> label, String id) {
        this.label = label;
        this.id = id;
    }

    /** Fixed, read-only wire name. */
    public String getName() { return "vertex"; }

    /** Ordered vertex label field names; cardinality is validated by the service. */
    public List<String> getLabel() { return label; }
    public void setLabel(List<String> label) { this.label = label; }

    /** Required vertex ID field name. */
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    /** Collection key field names returned by the service, or null if absent. */
    public List<String> getCk() {
        return ck == null ? null : Collections.unmodifiableList(ck);
    }

    /** Primary key field names returned by the service, or null if absent. */
    public List<String> getPk() {
        return pk == null ? null : Collections.unmodifiableList(pk);
    }

    /** Routing key field names returned by the service, or null if absent. */
    public List<String> getRouteKey() {
        return routeKey == null ? null : Collections.unmodifiableList(routeKey);
    }

    /** Optional typed key index configuration; null omits the field. */
    public Map<String, GraphStoreIndexConfig> getKeyIndexConfigs() { return keyIndexConfigs; }
    public void setKeyIndexConfigs(Map<String, GraphStoreIndexConfig> keyIndexConfigs) { this.keyIndexConfigs = keyIndexConfigs; }
}
