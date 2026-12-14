package com.aliyun.openservices.log.common;

import com.alibaba.fastjson.annotation.JSONField;
import java.io.Serializable;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Logical GraphStore schema; physical IDs, roles and versions remain service owned. */
public class GraphStoreEdgeLayout implements Serializable {
    private static final long serialVersionUID = 1L;
    /** Required source field names. */
    private GraphStoreEndpoint source;
    /** Required edge label field name. */
    private String label;
    /** Required target field names. */
    private GraphStoreEndpoint target;
    @JSONField(name = "ck")
    private List<String> ck;
    @JSONField(name = "pk")
    private List<String> pk;
    @JSONField(name = "routeKey")
    private List<String> routeKey;
    /** Optional typed key index configuration; null omits the field. */
    private Map<String, GraphStoreIndexConfig> keyIndexConfigs;

    public GraphStoreEdgeLayout() { }

    public GraphStoreEdgeLayout(GraphStoreEndpoint source, String label, GraphStoreEndpoint target) {
        this.source = source;
        this.label = label;
        this.target = target;
    }

    /** Fixed, read-only wire name. */
    public String getName() { return "edge"; }

    /** Required source field names. */
    public GraphStoreEndpoint getSource() { return source; }
    public void setSource(GraphStoreEndpoint source) { this.source = source; }

    /** Required edge label field name. */
    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    /** Required target field names. */
    public GraphStoreEndpoint getTarget() { return target; }
    public void setTarget(GraphStoreEndpoint target) { this.target = target; }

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
