package com.wechat.monitor.model;

import java.util.ArrayList;
import java.util.List;

public final class DynamicHookTargets {
    public static final DynamicHookTargets EMPTY = new Builder().build();

    private final String q1ClassName;
    private final String r1ClassName;
    private final String netSceneSendClassName;
    private final String messageInfoClassName;
    private final String messageStorageClassName;
    private final String messageStorageInsertHelperClassName;

    private DynamicHookTargets(Builder builder) {
        this.q1ClassName = safe(builder.q1ClassName);
        this.r1ClassName = safe(builder.r1ClassName);
        this.netSceneSendClassName = safe(builder.netSceneSendClassName);
        this.messageInfoClassName = safe(builder.messageInfoClassName);
        this.messageStorageClassName = safe(builder.messageStorageClassName);
        this.messageStorageInsertHelperClassName = safe(builder.messageStorageInsertHelperClassName);
    }

    public String[] q1Candidates(String[] fallback) {
        return prependUnique(fallback, q1ClassName);
    }

    public String[] r1Candidates(String[] fallback) {
        return prependUnique(fallback, r1ClassName);
    }

    public String[] netSceneSendCandidates(String[] fallback) {
        return prependUnique(fallback, netSceneSendClassName);
    }

    public String[] messageInfoCandidates(String[] fallback) {
        return prependUnique(fallback, messageInfoClassName);
    }

    public String[] messageStorageCandidates(String[] fallback) {
        return prependUnique(fallback, messageStorageClassName);
    }

    public String[] messageStorageInsertHelperCandidates(String[] fallback) {
        return prependUnique(fallback, messageStorageInsertHelperClassName);
    }

    public String summary() {
        return "Q1=" + valueOrNone(q1ClassName)
            + " R1=" + valueOrNone(r1ClassName)
            + " R0=" + valueOrNone(netSceneSendClassName)
            + " Msg=" + valueOrNone(messageInfoClassName)
            + " Storage=" + valueOrNone(messageStorageClassName)
            + " Helper=" + valueOrNone(messageStorageInsertHelperClassName);
    }

    private static String[] prependUnique(String[] fallback, String primary) {
        List<String> result = new ArrayList<>();
        if (primary != null && !primary.isEmpty()) {
            result.add(primary);
        }
        if (fallback != null) {
            for (String item : fallback) {
                if (item != null && !item.isEmpty() && !result.contains(item)) {
                    result.add(item);
                }
            }
        }
        return result.toArray(new String[result.size()]);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String valueOrNone(String value) {
        return value == null || value.isEmpty() ? "<none>" : value;
    }

    public static final class Builder {
        private String q1ClassName;
        private String r1ClassName;
        private String netSceneSendClassName;
        private String messageInfoClassName;
        private String messageStorageClassName;
        private String messageStorageInsertHelperClassName;

        public Builder q1ClassName(String value) {
            this.q1ClassName = value;
            return this;
        }

        public Builder r1ClassName(String value) {
            this.r1ClassName = value;
            return this;
        }

        public Builder netSceneSendClassName(String value) {
            this.netSceneSendClassName = value;
            return this;
        }

        public Builder messageInfoClassName(String value) {
            this.messageInfoClassName = value;
            return this;
        }

        public Builder messageStorageClassName(String value) {
            this.messageStorageClassName = value;
            return this;
        }

        public Builder messageStorageInsertHelperClassName(String value) {
            this.messageStorageInsertHelperClassName = value;
            return this;
        }

        public DynamicHookTargets build() {
            return new DynamicHookTargets(this);
        }
    }
}
