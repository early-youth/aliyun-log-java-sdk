package com.aliyun.openservices.log;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.alibaba.fastjson.serializer.SerializerFeature;
import com.aliyun.openservices.log.common.*;
import com.aliyun.openservices.log.internal.GraphStoreSchemaCodec;
import com.aliyun.openservices.log.request.CreateGraphStoreRequest;
import org.junit.Test;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class GraphStoreSchemaTest {
    @Test
    public void storeVersionIsReadOnly() {
        JSONObject json = new JSONObject();
        json.put("version", 1);
        GraphStoreBaseSchema base = GraphStoreSchemaCodec.readBaseSchema(json);
        assertEquals(Long.valueOf(1), base.getVersion());
        assertEquals(Long.valueOf(1), GraphStoreSchemaCodec.encode(base).getLong("version"));
        com.aliyun.openservices.log.request.CreateGraphStoreRequest request =
                new com.aliyun.openservices.log.request.CreateGraphStoreRequest("p", "s", 2, base);
        assertFalse(((JSONObject) request.getBody()).getJSONObject("baseSchema").containsKey("version"));
        assertEquals(Long.valueOf(1), base.getVersion());
        for (Object invalid : new Object[]{0, -1, 4294967296L, 1.5, "1"}) {
            json.put("version", invalid);
            try {
                GraphStoreSchemaCodec.readBaseSchema(json);
                fail("invalid version accepted: " + invalid);
            } catch (IllegalArgumentException expected) { }
        }
    }

    @Test
    public void updateUsesNativeBindingAndReplacementFields() {
        JSONObject input = wire(GraphStoreManagementTest.update("one"));
        input.put("ttlSeconds", null);
        input.put("newOption", true);
        GraphStoreCollectionSchemaUpdate update = input.toJavaObject(GraphStoreCollectionSchemaUpdate.class);
        assertNull(update.getTtlSeconds());
        assertFalse(wire(update).containsKey("ttlSeconds"));
        for (Long ttl : new Long[]{0L, -1L, Long.MAX_VALUE}) {
            input.put("ttlSeconds", ttl);
            assertEquals(ttl, input.toJavaObject(GraphStoreCollectionSchemaUpdate.class).getTtlSeconds());
        }
        input.put("graphLayout", "vertex");
        input.put("collectionKeyValues", new JSONArray());
        JSONObject json = wire(input.toJavaObject(GraphStoreCollectionSchemaUpdate.class));
        assertFalse(json.containsKey("graphLayout"));
        assertFalse(json.containsKey("collectionKeyValues"));
        assertTrue(json.getJSONArray("fields").isEmpty());
    }

    @Test
    public void layoutKeysAreReadOnlyAndNeverSentOnCreate() {
        for (boolean cms : new boolean[]{false, true}) {
            JSONObject json = wire(GraphStoreSchemaCodec.encode(GraphStoreManagementTest.base()));
            JSONArray layouts = json.getJSONArray("graphLayouts");
            JSONObject v = layouts.getJSONObject(0);
            JSONObject e = layouts.getJSONObject(1);
            if (cms) {
                v.put("label", Arrays.asList("domain", "vl"));
                e.getJSONObject("source").put("label", Arrays.asList("sd", "sl"));
                e.getJSONObject("target").put("label", Arrays.asList("td", "tl"));
            }
            v.put("ck", v.get("label"));
            v.put("pk", Collections.singletonList("vid"));
            v.put("routeKey", cms ? Arrays.asList("domain", "vl", "vid") : Arrays.asList("vl", "vid"));
            e.put("ck", cms ? Arrays.asList("sd", "sl", "el", "td", "tl") : Arrays.asList("sl", "el", "tl"));
            e.put("pk", Arrays.asList("sid", "tid"));
            e.put("routeKey", cms ? Arrays.asList("sd", "sl", "sid") : Arrays.asList("sl", "sid"));
            e.put("keyIndexConfigs", Collections.singletonMap("sid", new GraphStoreIndexConfig(true)));

            GraphStoreBaseSchema read = GraphStoreSchemaCodec.readBaseSchema(wire(json));
            GraphStoreVertexLayout vertex = read.getVertexLayout();
            GraphStoreEdgeLayout edge = read.getEdgeLayout();
            for (List<String> keys : Arrays.asList(vertex.getCk(), vertex.getPk(), vertex.getRouteKey(),
                    edge.getCk(), edge.getPk(), edge.getRouteKey())) {
                try {
                    keys.add("extra");
                    fail("writable layout keys");
                } catch (UnsupportedOperationException expected) { }
            }
            JSONArray sent = wire(new CreateGraphStoreRequest("p", "s", 1, read).getBody())
                    .getJSONObject("baseSchema").getJSONArray("graphLayouts");
            for (int i = 0; i < 2; i++) {
                JSONObject layout = sent.getJSONObject(i);
                assertFalse(layout.containsKey("ck"));
                assertFalse(layout.containsKey("pk"));
                assertFalse(layout.containsKey("routeKey"));
            }
            assertTrue(sent.getJSONObject(1).getJSONObject("keyIndexConfigs").containsKey("sid"));
            assertEquals(wire(json), wire(GraphStoreSchemaCodec.encode(read)));
            if (cms) {
                json.put("cmsMode", true);
                json.put("pkPrefixLength", 8);
                v.put("routeKey", Collections.singletonList("vid"));
                e.put("routeKey", Collections.singletonList("sid"));
                GraphStoreBaseSchema prefix = GraphStoreSchemaCodec.readBaseSchema(wire(json));
                try {
                    new CreateGraphStoreRequest("p", "s", 1, prefix).getBody();
                    fail("ID-only routing was silently changed");
                } catch (IllegalArgumentException expected) {
                    assertTrue(expected.getMessage().contains("custom vertex routeKey"));
                }
            }
        }
    }

    @Test
    public void baseLayoutMappingPreservesOptionalValuesAndInput() {
        GraphStoreBaseSchema base = GraphStoreManagementTest.base();
        base.getVertexLayout().setKeyIndexConfigs(Collections.singletonMap("vl", new GraphStoreIndexConfig(true)));
        JSONObject encoded = wire(GraphStoreSchemaCodec.encode(base));
        assertFalse(encoded.containsKey("vertexLayout"));
        JSONArray layouts = encoded.getJSONArray("graphLayouts");
        assertEquals("vertex", layouts.getJSONObject(0).getString("name"));
        assertEquals("edge", layouts.getJSONObject(1).getString("name"));
        assertFalse(layouts.getJSONObject(0).containsKey("ck"));
        layouts.getJSONObject(0).put("ck", new JSONArray());
        assertFalse(layouts.getJSONObject(0).containsKey("pk"));
        encoded.put("ttlSeconds", new BigInteger(String.valueOf(Long.MAX_VALUE)));
        encoded.put("timeStateEnable", true);
        encoded.put("cmsMode", true);
        encoded.put("newOption", true);
        String before = encoded.toJSONString();
        GraphStoreBaseSchema read = GraphStoreSchemaCodec.readBaseSchema(encoded);
        assertEquals(before, encoded.toJSONString());
        assertTrue(read.getVertexLayout().getCk().isEmpty());
        assertNull(read.getVertexLayout().getPk());
        assertEquals(Long.valueOf(Long.MAX_VALUE), read.getTtlSeconds());
        assertTrue(read.getVertexLayout().getKeyIndexConfigs().get("vl").getEnable());
        assertNull(read.getCommonFieldNames());
        assertEquals("edge", read.getEdgeLayout().getName());
        JSONObject reencoded = wire(GraphStoreSchemaCodec.encode(read));
        assertEquals(Boolean.TRUE, read.getTimeStateEnable());
        assertEquals(Boolean.TRUE, reencoded.getBoolean("timeStateEnable"));
        assertEquals(Boolean.TRUE, read.getCmsMode());
        assertEquals(Boolean.TRUE, reencoded.getBoolean("cmsMode"));
        assertFalse(reencoded.containsKey("newOption"));
    }

    @Test
    public void nativeEnumsAndNestedValuesRoundTrip() {
        GraphStoreCollectionSchema collection = GraphStoreManagementTest.collection("unicode\u0000\u96ea");
        GraphStoreIndexConfig full = new GraphStoreIndexConfig(true);
        full.setFullTextIndex(new GraphStoreFullTextIndex(" ,", false, false));
        GraphStoreIndexConfig range = new GraphStoreIndexConfig(true);
        range.setRangeIndex(new GraphStoreRangeIndex());
        collection.setFields(Arrays.asList(
                new GraphStoreFieldSchema("exact", GraphStoreFieldType.INT, new GraphStoreIndexConfig(true)),
                new GraphStoreFieldSchema("full", GraphStoreFieldType.STRING, full),
                new GraphStoreFieldSchema("range", GraphStoreFieldType.DOUBLE, range),
                new GraphStoreFieldSchema("bool", GraphStoreFieldType.BOOL, new GraphStoreIndexConfig(false))));
        collection.setCollectionKeyValues(Arrays.asList(new GraphStoreCollectionKeyValue("vl", "")));
        collection.setTtlSeconds(Long.MAX_VALUE);
        JSONObject encoded = wire(collection);
        assertEquals("vertex", encoded.getString("graphLayout"));
        encoded.put("newOption", true);
        JSONObject roundTrip = wire(encoded.toJavaObject(GraphStoreCollectionSchema.class));
        encoded.remove("newOption");
        assertEquals(encoded, roundTrip);
        collection.setGraphLayout(GraphStoreLayoutType.EDGE);
        assertEquals("edge", wire(collection).getString("graphLayout"));
        encoded.getJSONArray("fields").getJSONObject(0).put("type", "UNKNOWN");
        assertNull(encoded.toJavaObject(GraphStoreCollectionSchema.class).getFields().get(0).getType());
    }

    @Test
    public void missingSchemaValuesRemainNull() {
        assertNull(GraphStoreSchemaCodec.encode(null));
        assertNull(GraphStoreSchemaCodec.readBaseSchema(null));
        GraphStoreBaseSchema base = GraphStoreSchemaCodec.readBaseSchema(new JSONObject());
        assertNull(base.getTtlSeconds());
        assertNull(base.getIndexEnable());
        assertNull(base.getCommonFieldNames());
        assertNull(base.getVertexLayout());
        assertNull(base.getEdgeLayout());
        GraphStoreCollectionSchema collection = new JSONObject().toJavaObject(GraphStoreCollectionSchema.class);
        assertNull(collection.getName());
        assertNull(collection.getDescription());
        assertNull(collection.getGraphLayout());
        assertNull(collection.getCollectionKeyValues());
        assertNull(collection.getFields());
        GraphStoreCollectionSchemaUpdate update = new JSONObject().toJavaObject(GraphStoreCollectionSchemaUpdate.class);
        assertNull(update.getName());
        assertNull(update.getDescription());
        assertNull(update.getFields());
        JSONObject partial = new JSONObject();
        partial.put("graphLayouts", new JSONArray(Arrays.<Object>asList(
                JSONObject.parseObject("{\"name\":\"vertex\"}"), null,
                JSONObject.parseObject("{\"name\":\"unknown\"}"))));
        base = GraphStoreSchemaCodec.readBaseSchema(partial);
        assertNull(base.getVertexLayout().getId());
        assertNull(base.getVertexLayout().getLabel());
        assertNull(base.getEdgeLayout());
    }

    @Test
    public void labelArraysRoundTripWithoutSdkModeValidation() {
        for (java.util.List<String> labels : Arrays.asList(
                Collections.singletonList("kind"), Arrays.asList("tenant", "kind"),
                Arrays.asList("one", "two", "three"), Collections.<String>emptyList())) {
            GraphStoreBaseSchema base = new GraphStoreBaseSchema(3600L, false,
                    new GraphStoreVertexLayout(labels, "id"),
                    new GraphStoreEdgeLayout(new GraphStoreEndpoint(labels, "sid"), "relation",
                            new GraphStoreEndpoint(labels, "tid")));
            base.setCmsMode(true);
            base.setTimeStateEnable(true);
            JSONObject json = GraphStoreSchemaCodec.encode(base);
            GraphStoreBaseSchema read = GraphStoreSchemaCodec.readBaseSchema(json);
            assertEquals(labels, read.getVertexLayout().getLabel());
            assertEquals(labels, read.getEdgeLayout().getSource().getLabel());
            assertEquals(labels, read.getEdgeLayout().getTarget().getLabel());
            assertEquals("relation", read.getEdgeLayout().getLabel());
            com.aliyun.openservices.log.request.CreateGraphStoreRequest request =
                    new com.aliyun.openservices.log.request.CreateGraphStoreRequest("p", "s", 2, read);
            JSONObject body = ((JSONObject) request.getBody()).getJSONObject("baseSchema");
            assertFalse(body.containsKey("cmsMode"));
            assertFalse(body.containsKey("timeStateEnable"));
            assertEquals(labels, body.getJSONArray("graphLayouts").getJSONObject(0).getJSONArray("label"));
            assertEquals(Boolean.TRUE, read.getCmsMode());
        }
    }

    private static JSONObject wire(Object value) {
        return JSONObject.parseObject(JSONObject.toJSONString(value, SerializerFeature.DisableCircularReferenceDetect));
    }
}
