package com.aliyun.openservices.log;

import com.alibaba.fastjson.JSONObject;
import com.aliyun.openservices.log.common.Consts;
import com.aliyun.openservices.log.common.Consts.CompressType;
import com.aliyun.openservices.log.common.Logs;
import com.aliyun.openservices.log.common.auth.DefaultCredentials;
import com.aliyun.openservices.log.common.auth.StaticCredentialsProvider;
import com.aliyun.openservices.log.exception.LogException;
import com.aliyun.openservices.log.http.client.ClientConfiguration;
import com.aliyun.openservices.log.http.client.ClientErrorCode;
import com.aliyun.openservices.log.http.client.ClientException;
import com.aliyun.openservices.log.http.client.HttpMethod;
import com.aliyun.openservices.log.http.comm.DefaultServiceClient;
import com.aliyun.openservices.log.http.comm.ResponseMessage;
import com.aliyun.openservices.log.http.signer.SignVersion;
import com.aliyun.openservices.log.http.utils.IOUtils;
import com.aliyun.openservices.log.internal.ErrorCodes;
import com.aliyun.openservices.log.request.*;
import com.aliyun.openservices.log.response.GetGraphStoreDataResponse;
import com.aliyun.openservices.log.util.GzipUtils;
import com.aliyun.openservices.log.util.LZ4Encoder;
import com.aliyun.openservices.log.util.ZSTDEncoder;
import com.google.protobuf.ByteString;
import org.apache.commons.codec.binary.Hex;
import com.aliyun.openservices.log.request.DeleteGraphStoreRequest;
import com.aliyun.openservices.log.http.signer.SlsV4Signer;
import java.util.Collections;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static org.junit.Assert.*;

public class GraphStoreDataTest {
    private static final String ROWS = "{\"data\":{\"fields\":[\"a\",\"b\",\"c\"],"
            + "\"values\":[[null,\"\",\"雪\\u0000\"],[\"9223372036854775808\",\"[1,2]\",\"true\"]]},"
            + "\"status\":\"incomplete\",\"stats\":{\"rowCount\":2,\"elapsedMs\":-9223372036854775808,\"peakMemoryBytes\":18446744073709551615},\"warnings\":[\"雪\"]}";
    private static final GetGraphStoreDataRequest QUERY = new GetGraphStoreDataRequest("project", "store", "MATCH (n) RETURN n", 10, 20);

    private static Logs.LogGroup group(byte[] value) {
        return Logs.LogGroup.newBuilder().addLogs(Logs.Log.newBuilder().setTime(1)
                .addContents(Logs.Log.Content.newBuilder().setKey("binary").setValueBytes(ByteString.copyFrom(value))))
                .build();
    }

    private static String signature(HttpMethod method, String path, SignVersion version, String token, Map<String, String> headers, byte[] body) throws Exception {
        if (version == SignVersion.V4) {
            return new SlsV4Signer(new StaticCredentialsProvider(new DefaultCredentials("key", "secret", token)), "cn-hangzhou")
                    .signRequest(headers, method, path, Collections.<String, String>emptyMap(),
                            body, headers.get(Consts.X_LOG_DATE));
        }
        StringBuilder canonical = new StringBuilder(method.toString()).append('\n')
                .append(headers.getOrDefault(Consts.CONST_CONTENT_MD5, "")).append('\n')
                .append(headers.getOrDefault(Consts.CONST_CONTENT_TYPE, "")).append('\n').append(headers.get(Consts.CONST_DATE)).append('\n');
        for (Map.Entry<String, String> entry : new TreeMap<String, String>(headers).entrySet()) {
            if (entry.getKey().startsWith("x-log-") || entry.getKey().startsWith("x-acs-")) {
                canonical.append(entry.getKey()).append(':').append(entry.getValue()).append('\n');
            }
        }
        canonical.append(path);
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec("secret".getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
        return "LOG key:" + java.util.Base64.getEncoder().encodeToString(mac.doFinal(canonical.toString().getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void cmsEditHeaderIsOptInForManagementAndDataWrites() throws Exception {
        for (SignVersion version : new SignVersion[]{SignVersion.V1, SignVersion.V4}) {
            for (boolean edit : new boolean[]{false, true}) {
                ClientConfiguration config = new ClientConfiguration();
                config.setSignatureVersion(version);
                config.setRegion("cn-hangzhou");
                if (edit) config.addDefaultHeader("x-log-cms-edit", "true");
                try (Wire wire = new Wire(config, null)) {
                    wire.expectedMethod = HttpMethod.DELETE;
                    wire.client.deleteGraphStore(new DeleteGraphStoreRequest("project", "store"));
                    assertEquals(edit ? "true" : null, wire.headers.get("x-log-cms-edit"));
                    assertEquals(wire.headers.get(Consts.CONST_AUTHORIZATION),
                            signature(HttpMethod.DELETE, "/graphstore/store", version, null, wire.headers, wire.body));
                    wire.expectedMethod = HttpMethod.POST;
                    Logs.LogGroup logs = group(new byte[0]);
                    wire.client.postGraphStoreData(new PostGraphStoreDataRequest("project", "store", logs));
                    assertEquals(edit ? "true" : null, wire.headers.get("x-log-cms-edit"));
                    assertEquals(wire.headers.get(Consts.CONST_AUTHORIZATION),
                            signature(HttpMethod.POST, "/graphstore/store/write", version, null, wire.headers, wire.body));
                }
            }
        }
    }

    @Test
    public void typedJSONPreservesLabelsAndNestedPayloads() throws Exception {
        String body = "{\"status\":\"success\",\"data\":{\"fields\":[\"v\"],\"values\":[[{\"$type\":\"Integer\",\"_value\":\"9223372036854775807\"}],[{\"$type\":\"Integer\",\"_value\":\"-9223372036854775808\"}],[{\"$type\":\"Float\",\"_value\":\"1.0\"}],[{\"$type\":\"String\",\"_value\":\"1.0\"}],[{\"$type\":\"Float\",\"_value\":\"NaN\"}],[{\"$type\":\"Boolean\",\"_value\":true}],[{\"$type\":\"Null\",\"_value\":null}],[{\"$type\":\"String\",\"_value\":\"\"}],[{\"$type\":\"String\",\"_value\":\"雪\\u0000tail\"}],[{\"$type\":\"List\",\"_value\":[{\"$type\":\"Integer\",\"_value\":\"9007199254740993\"},{\"$type\":\"Null\",\"_value\":null}]}],[{\"$type\":\"Map\",\"_value\":{\"$type\":{\"$type\":\"String\",\"_value\":\"business\"},\"_value\":{\"$type\":\"String\",\"_value\":\"[1,2]\"}}}],[{\"$type\":\"Node\",\"_value\":{\"_element_id\":\"a\",\"_labels\":[\"N\"],\"_properties\":{\"n\":{\"$type\":\"Integer\",\"_value\":\"9223372036854775807\"}}}}],[{\"$type\":\"Relationship\",\"_value\":{\"_element_id\":\"r\",\"_start_node_element_id\":\"a\",\"_end_node_element_id\":\"b\",\"_type\":\"R\",\"_properties\":{}}}],[{\"$type\":\"Path\",\"_value\":[{\"$type\":\"Node\",\"_value\":{\"_element_id\":\"a\",\"_labels\":[\"N\"],\"_properties\":{\"n\":{\"$type\":\"Integer\",\"_value\":\"9223372036854775807\"}}}},{\"$type\":\"Relationship\",\"_value\":{\"_element_id\":\"r\",\"_start_node_element_id\":\"a\",\"_end_node_element_id\":\"b\",\"_type\":\"R\",\"_properties\":{}}},{\"$type\":\"Node\",\"_value\":{\"_element_id\":\"b\",\"_labels\":[],\"_properties\":{}}}]}],[{\"$type\":\"Date\",\"_value\":\"2026-10-21\"}],[{\"$type\":\"Point\",\"_value\":\"SRID=7203;POINT (1 2)\"}],[{\"$type\":\"FutureType\",\"_value\":{\"opaque\":[1,null]}}]]}}";
        for (SignVersion version : new SignVersion[]{SignVersion.V1, SignVersion.V4}) {
            ClientConfiguration config = new ClientConfiguration();
            config.setSignatureVersion(version);
            config.setRegion("cn-hangzhou");
            try (Wire wire = new Wire(config, null)) {
                wire.responseBody = body.getBytes(StandardCharsets.UTF_8);
                GetGraphStoreDataRequest request = new GetGraphStoreDataRequest("project", "store", "RETURN n");
                request.setResultFormat("typed_json");
                GetGraphStoreDataResponse result = wire.client.getGraphStoreData(request);
                assertEquals(JSONObject.parseObject(body).getJSONObject("data").getJSONArray("values"),
                        JSONObject.toJSON(result.getData().getValues()));
                assertEquals("9223372036854775807", ((Map<?, ?>) result.getData().getValues().get(0).get(0)).get("_value"));
                assertEquals("雪\u0000tail", ((Map<?, ?>) result.getData().getValues().get(8).get(0)).get("_value"));
            }
        }
    }

    @Test
    public void queryResultFormatWire() throws Exception {
        for (SignVersion version : new SignVersion[]{SignVersion.V1, SignVersion.V4}) {
            ClientConfiguration config = new ClientConfiguration();
            config.setSignatureVersion(version);
            config.setRegion("cn-hangzhou");
            try (Wire wire = new Wire(config, null)) {
                for (String format : new String[]{null, "json", "typed_json", "future-format"}) {
                    GetGraphStoreDataRequest request = new GetGraphStoreDataRequest("project", "store", "RETURN 42 AS n");
                    request.setResultFormat(format);
                    String cell = "typed_json".equals(format) ? "{\"$type\":\"Integer\",\"_value\":\"42\"}" : "42";
                    wire.responseBody = ("{\"status\":\"success\",\"data\":{\"fields\":[\"n\"],\"values\":[[" + cell + "]]}}").getBytes(StandardCharsets.UTF_8);
                    GetGraphStoreDataResponse response = wire.client.getGraphStoreData(request);
                    JSONObject sent = JSONObject.parseObject(new String(wire.body, StandardCharsets.UTF_8));
                    assertEquals(format != null, sent.containsKey("resultFormat"));
                    assertEquals(format, sent.getString("resultFormat"));
                    assertEquals(JSONObject.parse(cell), response.getData().getValues().get(0).get(0));
                    wire.check("query", Consts.CONST_SLS_JSON, version, null);
                }
            }
        }
    }

    @Test
    public void nativeWirePreservesBytesCompressionAndSignatures() throws Exception {
        byte[] binary = new byte[65536];
        for (int i = 0; i < binary.length; i++) { binary[i] = (byte) i; }
        for (SignVersion version : new SignVersion[]{SignVersion.V1, SignVersion.V4}) {
            for (String token : new String[]{null, "session-token"}) {
                ClientConfiguration config = new ClientConfiguration();
                config.setRegion("cn-hangzhou");
                config.setSignatureVersion(version);
                try (Wire wire = new Wire(config, token)) {
                    LogService client = wire.client;
                    for (Logs.LogGroup logs : new Logs.LogGroup[]{Logs.LogGroup.getDefaultInstance(), group(new byte[]{0, -1}), group(binary)}) {
                        PostGraphStoreDataRequest request = new PostGraphStoreDataRequest("project", "store", logs);
                        assertEquals(CompressType.LZ4, request.getCompressType());
                        for (CompressType compression : new CompressType[]{CompressType.NONE, CompressType.LZ4, CompressType.ZSTD, CompressType.GZIP}) {
                            request.setCompressType(compression);
                            assertEquals("request-id", client.postGraphStoreData(request).GetRequestId());
                            wire.check("write", Consts.CONST_PROTO_BUF, version, token);
                            assertEquals(String.valueOf(logs.toByteArray().length), wire.headers.get(Consts.CONST_X_SLS_BODYRAWSIZE));
                            assertEquals(compression == CompressType.NONE ? null : compression.toString(), wire.headers.get(Consts.CONST_X_SLS_COMPRESSTYPE));
                            byte[] decoded = wire.body;
                            if (compression == CompressType.LZ4) decoded = LZ4Encoder.decompressFromLhLz4Chunk(decoded, logs.toByteArray().length);
                            if (compression == CompressType.ZSTD) decoded = ZSTDEncoder.decompress(decoded, logs.toByteArray().length);
                            if (compression == CompressType.GZIP) decoded = GzipUtils.uncompress(decoded);
                            assertArrayEquals(logs.toByteArray(), decoded);
                        }
                    }
                    String query = "MATCH (n) WHERE n.x=\"雪\\\n\u0000\" RETURN n";
                    GetGraphStoreDataRequest request = new GetGraphStoreDataRequest("project", "store", query, 0, 0xffffffffL);
                    request.setSession("opaque\u0000雪");
                    GetGraphStoreDataResponse result = client.getGraphStoreData(request);
                    wire.check("query", Consts.CONST_SLS_JSON, version, token);
                    assertEquals(String.valueOf(wire.body.length), wire.headers.get(Consts.CONST_X_SLS_BODYRAWSIZE));
                    assertEquals("lz4", wire.headers.get(Consts.CONST_ACCEPT_ENCODING));
                    JSONObject body = JSONObject.parseObject(new String(wire.body, StandardCharsets.UTF_8));
                    assertEquals(4, body.size());
                    assertEquals(query, body.get("query"));
                    assertEquals(0L, body.getLongValue("start"));
                    assertEquals(0xffffffffL, body.getLongValue("end"));
                    assertEquals("opaque\u0000雪", body.get("session"));
                    assertRows(result);
                }
            }
        }
    }

    @Test
    public void structuredValuesRemainNativeForBothSignatures() throws Exception {
        for (SignVersion version : new SignVersion[]{SignVersion.V1, SignVersion.V4}) {
            ClientConfiguration config = new ClientConfiguration();
            config.setRegion("cn-hangzhou");
            config.setSignatureVersion(version);
            try (Wire wire = new Wire(config, null)) {
                JSONObject value = JSONObject.parseObject(ROWS);
                String cells = "[9223372036854775807,true,1.25,null,\"\",[1,null],"
                        + "{\"value_base64\":\"business\"},\"[1,2]\",\"雪\\u0000tail\"]";
                value.getJSONObject("data").put("values", JSONObject.parseArray("[" + cells + "]"));
                wire.responseBody = value.toJSONString().getBytes(StandardCharsets.UTF_8);
                java.util.List<Object> row = wire.client.getGraphStoreData(QUERY).getData().getValues().get(0);
                wire.check("query", Consts.CONST_SLS_JSON, version, null);
                assertEquals(Long.MAX_VALUE, row.get(0));
                assertEquals(Boolean.TRUE, row.get(1));
                assertEquals(new java.math.BigDecimal("1.25"), row.get(2));
                assertNull(row.get(3));
                assertEquals("", row.get(4));
                assertEquals(Arrays.asList(1, null), row.get(5));
                assertEquals("business", ((Map<?, ?>) row.get(6)).get("value_base64"));
                assertEquals("[1,2]", row.get(7));
                assertEquals("雪\u0000tail", row.get(8));
            }
        }
    }

    @Test
    public void closedInt64TimeRangeAndDefaultsAreSentExactly() throws Exception {
        try (Wire wire = new Wire(new ClientConfiguration(), null)) {
            for (GetGraphStoreDataRequest request : new GetGraphStoreDataRequest[]{
                    new GetGraphStoreDataRequest("project", "store", "q"),
                    new GetGraphStoreDataRequest("project", "store", "q", 0, 0),
                    new GetGraphStoreDataRequest("project", "store", "q", 4294967296L, Long.MAX_VALUE)}) {
                wire.client.getGraphStoreData(request);
                JSONObject body = JSONObject.parseObject(new String(wire.body, StandardCharsets.UTF_8));
                assertEquals(3, body.size());
                assertEquals(request.getStart(), body.getLongValue("start"));
                assertEquals(request.getEnd(), body.getLongValue("end"));
                assertFalse(body.containsKey("from"));
                assertFalse(body.containsKey("to"));
                assertFalse(body.containsKey("session"));
            }
        }
    }

    @Test
    public void validationAndNativeRawSizeLimitsPrecedeSending() throws Exception {
        try (Wire wire = new Wire(new ClientConfiguration(), null)) {
            Client client = wire.client;
            expect(ErrorCodes.INVALID_PARAMETER, () -> client.postGraphStoreData(null));
            expect(ErrorCodes.INVALID_PARAMETER, () -> client.getGraphStoreData(null));
            expect(ErrorCodes.INVALID_PARAMETER, () -> client.postGraphStoreData(new PostGraphStoreDataRequest("project", "store", null)));
            for (String name : new String[]{null, "", "../store", "store/next", "store?x", "雪"}) {
                expect(ErrorCodes.INVALID_PARAMETER, () -> client.postGraphStoreData(new PostGraphStoreDataRequest("project", name, group(new byte[0]))));
                expect(ErrorCodes.INVALID_PARAMETER, () -> client.getGraphStoreData(new GetGraphStoreDataRequest("project", name, "q", 10, 20)));
            }
            for (String empty : new String[]{null, ""}) {
                expect(ErrorCodes.INVALID_PARAMETER, () -> client.postGraphStoreData(new PostGraphStoreDataRequest(empty, "store", group(new byte[0]))));
                expect(ErrorCodes.INVALID_PARAMETER, () -> client.getGraphStoreData(new GetGraphStoreDataRequest(empty, "store", "q", 10, 20)));
                expect(ErrorCodes.INVALID_PARAMETER, () -> client.getGraphStoreData(new GetGraphStoreDataRequest("project", "store", empty, 10, 20)));
            }
            Logs.LogGroup partial = Logs.LogGroup.newBuilder().addLogs(Logs.Log.newBuilder().buildPartial()).buildPartial();
            for (long[] range : new long[][]{{2, 1}, {-1, 1}, {0, -1}}) {
                expect(ErrorCodes.INVALID_PARAMETER, () -> client.getGraphStoreData(
                        new GetGraphStoreDataRequest("project", "store", "q", range[0], range[1])));
            }
            expect(ErrorCodes.INVALID_PARAMETER, () -> client.postGraphStoreData(new PostGraphStoreDataRequest("project", "store", partial)));
            PostGraphStoreDataRequest request = new PostGraphStoreDataRequest("project", "store", group(new byte[256]));
            request.setCompressType(null);
            expect(ErrorCodes.INVALID_PARAMETER, () -> client.postGraphStoreData(request));
            assertEquals(0, wire.calls);
            request.setCompressType(CompressType.LZ4);
            int size = request.getLogGroup().toByteArray().length;
            int putLimit = Consts.CONST_MAX_PUT_SIZE, postLimit = Consts.CONST_MAX_POST_BODY_SIZE;
            try {
                Consts.CONST_MAX_PUT_SIZE = size - 1;
                Consts.CONST_MAX_POST_BODY_SIZE = size - 1;
                expect("InvalidLogSize", () -> client.postGraphStoreData(request));
                Consts.CONST_MAX_PUT_SIZE = size;
                expect("PostBodyTooLarge", () -> client.postGraphStoreData(request));
                assertEquals(0, wire.calls);
                Consts.CONST_MAX_POST_BODY_SIZE = size;
                client.postGraphStoreData(request);
                assertEquals(1, wire.calls);
            } finally {
                Consts.CONST_MAX_PUT_SIZE = putLimit;
                Consts.CONST_MAX_POST_BODY_SIZE = postLimit;
            }
        }
    }

    @Test
    public void malformedRowsFailWithoutPartialResultsOrRetries() throws Exception {
        try (Wire wire = new Wire(new ClientConfiguration(), null)) {
            for (String bad : new String[]{"[]", ROWS + "{}", ROWS + "\u0000tail",
                    ROWS.replace("\\u0000", "\\u00xz"),
                    "{\"header\":[],\"data\":[],\"meta\":{}}"}) {
                wire.bad(bad.getBytes(StandardCharsets.UTF_8));
            }
            wire.bad(new byte[]{(byte) 0xff});
            char[] brackets = new char[20000];
            Arrays.fill(brackets, '[');
            String nested = new String(brackets) + "0";
            Arrays.fill(brackets, ']');
            wire.bad((ROWS.substring(0, ROWS.length() - 1) + ",\"extra\":" + nested + new String(brackets) + "}")
                    .getBytes(StandardCharsets.UTF_8));
            wire.responseBody = "{\"data\":{\"fields\":[],\"values\":[]},\"status\":\"success\"}".getBytes(StandardCharsets.UTF_8);
            assertTrue(wire.client.getGraphStoreData(QUERY).getData().getValues().isEmpty());
            char[] manyEscapes = new char[100000];
            Arrays.fill(manyEscapes, '\n');
            String cell = new String(manyEscapes);
            wire.responseBody = ROWS.replace("\"雪\\u0000\"", JSONObject.toJSONString(cell)).getBytes(StandardCharsets.UTF_8);
            assertEquals(cell, wire.client.getGraphStoreData(QUERY).getData().getValues().get(0).get(2));
        }
    }

    @Test
    public void queryUsesLogStoreConversionsAndIgnoresAdditionalMembers() throws Exception {
        try (Wire wire = new Wire(new ClientConfiguration(), null)) {
            for (String value : new String[]{
                    ROWS.replace("[null,\"\",\"雪\\u0000\"]", "[]"),
                    ROWS.replace("null,\"\"", "false,\"\""),
                    ROWS.replace("null,\"\"", "3,\"\""),
                    ROWS.replace("null,\"\"", "{},\"\""),
                    ROWS.replace("[\"a\",", "[null,"),
                    ROWS.replace("[\"雪\"]", "[1]"),
                    ROWS.replace("-9223372036854775808", "\"2\""),
                    ROWS.replace("-9223372036854775808", "2.0"),
                    ROWS.replace("\"elapsedMs\":", "\"diagnostic\":{},\"elapsedMs\":"),
                    ROWS.substring(0, ROWS.length() - 1) + ",\"extra\":1}"}) {
                wire.responseBody = value.getBytes(StandardCharsets.UTF_8);
                wire.client.getGraphStoreData(QUERY);
            }
            wire.responseBody = ROWS.replace("null,\"\"", "42,\"\"").getBytes(StandardCharsets.UTF_8);
            assertEquals(42, wire.client.getGraphStoreData(QUERY).getData().getValues().get(0).get(0));
            JSONObject value = JSONObject.parseObject(ROWS);
            value.getJSONObject("data").put("values", JSONObject.parseArray("[[null,\"\",42,1.25,true,{\"x\":1},[1,null]]]"));
            wire.responseBody = value.toJSONString().getBytes(StandardCharsets.UTF_8);
            assertEquals(JSONObject.parseArray("[null,\"\",42,1.25,true,{\"x\":1},[1,null]]").toJavaList(Object.class),
                    wire.client.getGraphStoreData(QUERY).getData().getValues().get(0));
        }
    }

    @Test
    public void lz4ResponseUsesSharedDecoderAndPreservesErrors() throws Exception {
        try (Wire wire = new Wire(new ClientConfiguration(), null)) {
            byte[] raw = ROWS.getBytes(StandardCharsets.UTF_8);
            byte[] compressed = LZ4Encoder.compressToLhLz4Chunk(raw);
            wire.responseBody = compressed;
            wire.responseHeaders.put(Consts.CONST_X_SLS_COMPRESSTYPE, "lz4");
            wire.responseHeaders.put(Consts.CONST_X_SLS_BODYRAWSIZE, String.valueOf(raw.length));
            assertRows(wire.client.getGraphStoreData(QUERY));
            for (String size : new String[]{null, "", "-1", "0", "abc", "4294967296", "9223372036854775808", String.valueOf(raw.length - 1), String.valueOf(raw.length + 1)}) {
                wire.responseHeaders.put(Consts.CONST_X_SLS_BODYRAWSIZE, size);
                wire.bad(compressed);
            }
            wire.responseHeaders.put(Consts.CONST_X_SLS_BODYRAWSIZE, String.valueOf(raw.length));
            wire.bad(Arrays.copyOf(compressed, compressed.length - 1));
            wire.responseBody = Arrays.copyOf(compressed, compressed.length + 1);
            assertRows(wire.client.getGraphStoreData(QUERY)); // Shared LogStore decoder accepts trailing compressed bytes.
            for (String compression : new String[]{"none", "zstd", "deflate", "unknown"}) {
                wire.responseHeaders.put(Consts.CONST_X_SLS_COMPRESSTYPE, compression);
                wire.bad(raw);
            }
        }
    }

    @Test
    public void errorsAndRetriesFollowNativeLogStorePaths() throws Exception {
        for (boolean disabled : new boolean[]{false, true}) {
            ClientConfiguration config = new ClientConfiguration();
            config.setMaxErrorRetry(1);
            config.setRetryDisabled(disabled);
            try (Wire wire = new Wire(config, null)) {
                PostGraphStoreDataRequest write = new PostGraphStoreDataRequest("project", "store", group(new byte[]{0, -1}));
                for (Call call : new Call[]{() -> wire.client.postGraphStoreData(write), () -> wire.client.getGraphStoreData(QUERY)}) {
                    for (int status : new int[]{400, 401, 403, 404, 409, 413, 500, 502, 503, 504}) {
                        wire.status = status;
                        int before = wire.calls;
                        LogException error = expect("ServiceError", call);
                        assertEquals(status, error.GetHttpCode());
                        assertEquals("request-id", error.GetRequestId());
                        assertEquals(before + 1, wire.calls);
                    }
                }
                wire.status = 200;
                wire.networkFailures = 1;
                int before = wire.calls;
                if (disabled) expect("RequestError", () -> wire.client.postGraphStoreData(write));
                else wire.client.postGraphStoreData(write);
                assertEquals(before + (disabled ? 1 : 2), wire.calls);
                wire.networkFailures = 100;
                before = wire.calls;
                expect("RequestError", () -> wire.client.postGraphStoreData(write));
                assertEquals(before + (disabled ? 1 : 4), wire.calls);
                before = wire.calls;
                expect("RequestError", () -> wire.client.getGraphStoreData(QUERY));
                assertEquals(before + (disabled ? 1 : 2), wire.calls);
            }
        }
    }

    @Test
    public void queryOutcomeAndOptionalStats() throws Exception {
        try (Wire wire = new Wire(new ClientConfiguration(), null)) {
            for (String status : new String[]{"success", "incomplete", "error", "unknown", ""}) {
                JSONObject value = JSONObject.parseObject(ROWS);
                value.put("status", status);
                value.put("error_code", "InvalidQuery");
                value.put("error", "detail");
                value.remove("stats");
                value.remove("warnings");
                wire.responseBody = JSONObject.toJSONBytes(value);
                GetGraphStoreDataResponse result = wire.client.getGraphStoreData(QUERY);
                assertEquals(status, result.getStatus());
                assertNull(result.getStats());
                assertNull(result.getWarnings());
            }
            for (String body : new String[]{"", "null", "{}", "{\"data\":null,\"status\":null,\"stats\":null,\"warnings\":null}"}) {
                wire.responseBody = body.getBytes(StandardCharsets.UTF_8);
                GetGraphStoreDataResponse result = wire.client.getGraphStoreData(QUERY);
                assertNull(result.getData());
                assertNull(result.getStatus());
                assertNull(result.getStats());
                assertNull(result.getWarnings());
            }
            for (String field : new String[]{"data", "status", "fields", "values", "rowCount", "elapsedMs", "peakMemoryBytes"}) {
                for (boolean missing : new boolean[]{true, false}) {
                    JSONObject value = JSONObject.parseObject(ROWS);
                    JSONObject target = value.containsKey(field) ? value
                            : value.getJSONObject("data").containsKey(field) ? value.getJSONObject("data") : value.getJSONObject("stats");
                    if (missing) target.remove(field); else target.put(field, null);
                    wire.responseBody = JSONObject.toJSONBytes(value, com.alibaba.fastjson.serializer.SerializerFeature.WriteMapNullValue);
                    GetGraphStoreDataResponse result = wire.client.getGraphStoreData(QUERY);
                    if (field.equals("data")) assertNull(result.getData());
                    if (field.equals("status")) assertNull(result.getStatus());
                    if (field.equals("fields")) assertNull(result.getData().getFields());
                    if (field.equals("values")) assertNull(result.getData().getValues());
                    if (field.equals("rowCount")) assertNull(result.getStats().getRowCount());
                    if (field.equals("elapsedMs")) assertEquals(0, result.getStats().getElapsedMs());
                    if (field.equals("peakMemoryBytes")) assertNull(result.getStats().getPeakMemoryBytes());
                }
            }
            wire.responseBody = "{\"data\":{},\"stats\":{},\"warnings\":[]}".getBytes(StandardCharsets.UTF_8);
            GetGraphStoreDataResponse empty = wire.client.getGraphStoreData(QUERY);
            assertNull(empty.getData().getFields());
            assertNull(empty.getData().getValues());
            assertNull(empty.getStats().getRowCount());
            assertEquals(0, empty.getStats().getElapsedMs());
            assertNull(empty.getStats().getPeakMemoryBytes());
            assertTrue(empty.getWarnings().isEmpty());
            wire.responseBody = "{\"stats\":{\"rowCount\":7}}".getBytes(StandardCharsets.UTF_8);
            GetGraphStoreDataResponse partial = wire.client.getGraphStoreData(QUERY);
            assertEquals(java.math.BigInteger.valueOf(7), partial.getStats().getRowCount());
            assertEquals(0, partial.getStats().getElapsedMs());
            assertNull(partial.getStats().getPeakMemoryBytes());
            for (String number : new String[]{"-1", "18446744073709551616"}) {
                JSONObject value = JSONObject.parseObject(ROWS);
                java.math.BigInteger expected = new java.math.BigInteger(number);
                value.getJSONObject("stats").put("rowCount", expected);
                value.getJSONObject("stats").put("peakMemoryBytes", expected);
                wire.responseBody = JSONObject.toJSONBytes(value);
                GetGraphStoreDataResponse result = wire.client.getGraphStoreData(QUERY);
                assertEquals(expected, result.getStats().getRowCount());
                assertEquals(expected, result.getStats().getPeakMemoryBytes());
            }
        }
    }

    @Test
    public void queryErrorsPreservePublicCodeAndContext() throws Exception {
        try (Wire wire = new Wire(new ClientConfiguration(), null)) {
            for (int http : new int[]{400, 403, 500}) {
                wire.status = http;
                LogException error = expect("ServiceError", () -> wire.client.getGraphStoreData(QUERY));
                assertEquals(http, error.GetHttpCode());
                assertEquals("request-id", error.GetRequestId());
                assertEquals("failed", error.GetErrorMessage());
            }
            for (String bad : new String[]{"{}", "{\"status\":\"error\",\"error_code\":null,\"error\":\"failed\"}"}) {
                expect("InvalidErrorResponse", () -> wire.client.ErrorCheck(JSONObject.parseObject(bad), "request-id", 400, bad));
            }
        }
    }

    private static void assertRows(GetGraphStoreDataResponse result) {
        assertEquals("request-id", result.GetRequestId());
        assertEquals(Arrays.asList("a", "b", "c"), result.getData().getFields());
        assertEquals(Arrays.asList(null, "", "雪\u0000"), result.getData().getValues().get(0));
        assertEquals(Arrays.asList("9223372036854775808", "[1,2]", "true"), result.getData().getValues().get(1));
        assertEquals(Long.MIN_VALUE, result.getStats().getElapsedMs());
        assertEquals("incomplete", result.getStatus());
        assertEquals(new java.math.BigInteger("18446744073709551615"), result.getStats().getPeakMemoryBytes());
        assertEquals(Arrays.asList("雪"), result.getWarnings());
    }

    private interface Call { void run() throws LogException; }

    private static LogException expect(String code, Call call) throws Exception {
        try { call.run(); fail("expected " + code); }
        catch (LogException error) { assertEquals(code, error.GetErrorCode()); return error; }
        throw new AssertionError("unreachable");
    }


    @Test
    public void queryMetaSurvivesSuccessAndErrors() throws Exception {
        ClientConfiguration config = new ClientConfiguration();
        config.setRetryDisabled(true);
        String nested = "{\"text\":\"雪\\u0000tail\",\"n\":18446744073709551615,\"nested\":[null,true,{\"error\":\"original\"}]}";
        for (String meta : new String[]{null, "null", "{}", nested}) {
            for (String format : new String[]{"json", "typed_json"}) {
                for (String outcome : new String[]{"success", "incomplete"}) {
                    for (boolean compressed : new boolean[]{false, true}) {
                        try (Wire wire = new Wire(config, null)) {
                            String body = "{\"status\":\"" + outcome + "\",\"data\":{\"fields\":[],\"values\":[]}";
                            if (meta != null) body += ",\"meta\":" + meta;
                            body += "}";
                            byte[] raw = body.getBytes(StandardCharsets.UTF_8);
                            wire.responseBody = compressed ? LZ4Encoder.compressToLhLz4Chunk(raw) : raw;
                            if (compressed) {
                                wire.responseHeaders.put(Consts.CONST_X_SLS_COMPRESSTYPE, "lz4");
                                wire.responseHeaders.put(Consts.CONST_X_SLS_BODYRAWSIZE, String.valueOf(raw.length));
                            }
                            GetGraphStoreDataRequest request = new GetGraphStoreDataRequest("project", "store", "RETURN 1");
                            request.setResultFormat(format);
                            GetGraphStoreDataResponse result = wire.client.getGraphStoreData(request);
                            assertEquals(JSONObject.parseObject(meta), result.getMeta());
                            assertEquals(outcome, result.getStatus());
                        }
                    }
                }
                for (int status : new int[]{400, 500}) {
                    try (Wire wire = new Wire(config, null)) {
                        wire.status = status;
                        wire.errorResponse = "{\"status\":\"error\",\"error_code\":\"InternalServerError\",\"error\":\"Public message unchanged\""
                                + (meta == null ? "" : ",\"meta\":" + meta) + "}";
                        LogException error = expect("InternalServerError", () -> wire.client.getGraphStoreData(QUERY));
                        assertEquals(JSONObject.parseObject(meta), error.getMeta());
                        assertEquals("Public message unchanged", error.GetErrorMessage());
                        assertEquals("request-id", error.getRequestId());
                        assertEquals(status, error.getHttpCode());
                        assertEquals(wire.errorResponse, error.getRawResponseError());
                    }
                }
            }
        }
        LogException ordinary = new LogException(400, "ParameterInvalid", "ordinary", "id",
                "{\"errorCode\":\"ParameterInvalid\",\"errorMessage\":\"ordinary\",\"meta\":{\"ignored\":true}}");
        assertNull(ordinary.getMeta());
        assertNull(new LogException("ClientError", "network", "").getMeta());
    }

    @Test
    public void malformedQueryErrorMetaUsesNativeException() throws Exception {
        ClientConfiguration config = new ClientConfiguration();
        config.setRetryDisabled(true);
        try (Wire wire = new Wire(config, null)) {
            for (int status : new int[]{400, 500}) {
                wire.status = status;
                for (String meta : new String[]{"42", "[]", "\"text\"", "true"}) {
                    wire.errorResponse = "{\"status\":\"error\",\"error_code\":\"InvalidQuery\",\"error\":\"detail\",\"meta\":" + meta + "}";
                    LogException error = expect("InvalidErrorResponse", () -> wire.client.getGraphStoreData(QUERY));
                    assertEquals(status, error.getHttpCode());
                    assertEquals("request-id", error.getRequestId());
                    assertNull(error.getMeta());
                }
            }
        }
    }

    private static class Wire extends DefaultServiceClient implements AutoCloseable {
        final Client client;
        int calls, networkFailures, status = 200;
        String uri, errorResponse;
        Map<String, String> headers;
        final Map<String, String> responseHeaders = new HashMap<String, String>();
        byte[] body, responseBody = ROWS.getBytes(StandardCharsets.UTF_8);

        HttpMethod expectedMethod = HttpMethod.POST;

        Wire(ClientConfiguration config, String token) {
            super(config);
            client = new Client("http://example.com", new StaticCredentialsProvider(
                    new DefaultCredentials("key", "secret", token)), this, "127.0.0.1");
        }

        @Override
        public ResponseMessage sendRequestCore(Request request, String charset) throws IOException {
            calls++;
            assertEquals(expectedMethod, request.getMethod());
            uri = request.getUri();
            headers = new HashMap<String, String>(request.getHeaders());
            body = request.getContent() == null ? new byte[0] : IOUtils.readStreamAsByteArray(request.getContent());
            if (networkFailures-- > 0) throw new ClientException("timeout", ClientErrorCode.SOCKET_TIMEOUT, "");
            ResponseMessage response = new ResponseMessage();
            response.setStatusCode(status);
            response.getHeaders().putAll(responseHeaders);
            response.addHeader(Consts.CONST_X_SLS_REQUESTID, "request-id");
            String errorBody = uri.endsWith("/query")
                    ? "{\"status\":\"error\",\"error_code\":\"ServiceError\",\"error\":\"failed\"}"
                    : "{\"errorCode\":\"ServiceError\",\"errorMessage\":\"failed\"}";
            if (errorResponse != null) errorBody = errorResponse;
            byte[] bytes = status == 200 ? responseBody : errorBody.getBytes(StandardCharsets.UTF_8);
            response.setContent(new ByteArrayInputStream(bytes));
            if (status != 200) response.setErrorResponseAsString(new String(bytes, StandardCharsets.UTF_8));
            return response;
        }

        void check(String operation, String contentType, SignVersion version, String token) throws Exception {
            assertEquals("http://project.example.com/graphstore/store/" + operation, uri);
            assertEquals(contentType, headers.get(Consts.CONST_CONTENT_TYPE));
            assertEquals(token, headers.get(Consts.CONST_X_ACS_SECURITY_TOKEN));
            assertTrue(headers.get(Consts.CONST_AUTHORIZATION).startsWith(version == SignVersion.V1
                    ? "LOG key:" : "SLS4-HMAC-SHA256 Credential=key/"));
            String digest = Hex.encodeHexString(MessageDigest.getInstance(version == SignVersion.V1 ? "MD5" : "SHA-256").digest(body));
            assertEquals(version == SignVersion.V1 ? (body.length == 0 ? null : digest.toUpperCase(Locale.ROOT)) : digest,
                    headers.get(version == SignVersion.V1 ? Consts.CONST_CONTENT_MD5 : Consts.X_LOG_CONTENT_SHA256));
        }

        void bad(byte[] bytes) throws Exception {
            responseBody = bytes;
            int before = calls;
            LogException error;
            try { error = expect(ErrorCodes.BAD_RESPONSE, () -> client.getGraphStoreData(QUERY)); }
            catch (AssertionError failure) { throw new AssertionError(new String(bytes, StandardCharsets.UTF_8), failure); }
            assertEquals(200, error.GetHttpCode());
            assertEquals("request-id", error.GetRequestId());
            assertEquals(before + 1, calls);
        }

        @Override
        public void close() { client.shutdown(); }
    }
}
