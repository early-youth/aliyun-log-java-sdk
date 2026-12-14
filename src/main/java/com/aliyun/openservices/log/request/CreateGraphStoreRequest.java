package com.aliyun.openservices.log.request;

import com.aliyun.openservices.log.http.client.HttpMethod;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.aliyun.openservices.log.common.GraphStoreBaseSchema;
import com.aliyun.openservices.log.internal.GraphStoreSchemaCodec;
import java.util.ArrayList;
import java.util.List;

/** Request for the CreateGraphStore management API. Schemas use concrete logical models. */
public class CreateGraphStoreRequest extends BasicRequest {
    private static final long serialVersionUID = 1L;
    private String storeName;
    private int shardCount;
    private GraphStoreBaseSchema baseSchema;

    public CreateGraphStoreRequest(String project, String storeName, int shardCount, GraphStoreBaseSchema baseSchema) {
        super(project);
        this.storeName = storeName;
        this.shardCount = shardCount;
        this.baseSchema = baseSchema;
    }

    public String getStoreName() {
        return storeName;
    }

    public void setStoreName(String storeName) {
        this.storeName = storeName;
    }

    public int getShardCount() {
        return shardCount;
    }

    public void setShardCount(int shardCount) {
        this.shardCount = shardCount;
    }

    public GraphStoreBaseSchema getBaseSchema() {
        return baseSchema;
    }

    public void setBaseSchema(GraphStoreBaseSchema baseSchema) {
        this.baseSchema = baseSchema;
    }

    @Override
    public HttpMethod getMethod() {
        return HttpMethod.POST;
    }

    @Override
    public String getUri() {
        return "/graphstore";
    }

    @Override
    public Object getBody() {
        JSONObject body = new JSONObject();
        body.put("storeName", storeName);
        body.put("shardCount", shardCount);
        JSONObject schema = GraphStoreSchemaCodec.encode(baseSchema);
        if (schema != null) {
            schema.remove("version");
            schema.remove("cmsMode");
            schema.remove("timeStateEnable");
            JSONArray layouts = schema.getJSONArray("graphLayouts");
            if (layouts != null) {
                for (int i = 0; i < layouts.size(); i++) {
                    JSONObject layout = layouts.getJSONObject(i);
                    if (layout != null) omitReadOnlyKeys(layout);
                }
            }
        }
        body.put("baseSchema", schema);
        return body;
    }

    // A Get response can be reused for Create only if omitting the keys preserves the layout.
    private static void omitReadOnlyKeys(JSONObject layout) {
        Object ck = layout.remove("ck");
        Object pk = layout.remove("pk");
        Object routeKey = layout.remove("routeKey");
        if (ck == null && pk == null && routeKey == null) return;

        boolean edge = "edge".equals(layout.getString("name"));
        JSONObject source = edge ? layout.getJSONObject("source") : layout;
        JSONObject target = edge ? layout.getJSONObject("target") : null;
        if (source == null || source.getJSONArray("label") == null ||
                (edge && (target == null || target.getJSONArray("label") == null))) {
            throw new IllegalArgumentException("Cannot reuse GraphStore keys without their layout");
        }
        List<Object> labels = new ArrayList<Object>(source.getJSONArray("label"));
        List<Object> route = new ArrayList<Object>(labels);
        route.add(source.get("id"));
        List<Object> ids = new ArrayList<Object>();
        ids.add(source.get("id"));
        if (edge) {
            labels.add(layout.get("label"));
            labels.addAll(target.getJSONArray("label"));
            ids.add(target.get("id"));
        }
        String custom = ck != null && !labels.equals(ck) ? "ck"
                : pk != null && !ids.equals(pk) ? "pk"
                : routeKey != null && !route.equals(routeKey) ? "routeKey" : null;
        if (custom != null) {
            throw new IllegalArgumentException("CreateGraphStore cannot copy custom " +
                    layout.getString("name") + " " + custom);
        }
    }
}
