package com.aliyun.openservices.log.common;

import java.io.Serializable;

/** A shard from the committed GraphStore routing snapshot. */
public class GraphStoreShardInfo implements Serializable {
    private static final long serialVersionUID = 1L;
    private final int shardId;

    private final String status;
    private final String inclusiveBeginKey;
    private final String exclusiveEndKey;
    private final long createTime;

    public GraphStoreShardInfo(int shardId, String status, String inclusiveBeginKey, String exclusiveEndKey, long createTime) {
        this.shardId = shardId;
        this.status = status;
        this.inclusiveBeginKey = inclusiveBeginKey;
        this.exclusiveEndKey = exclusiveEndKey;
        this.createTime = createTime;
    }
    public String getStatus() { return status; }
    public String getInclusiveBeginKey() { return inclusiveBeginKey; }
    public String getExclusiveEndKey() { return exclusiveEndKey; }
    public long getCreateTime() { return createTime; }
    public int getShardId() { return shardId; }
}
