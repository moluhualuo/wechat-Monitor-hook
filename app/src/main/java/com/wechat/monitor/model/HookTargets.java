package com.wechat.monitor.model;

public final class HookTargets {
    public static final String WECHAT_PACKAGE = "com.tencent.mm";
    // 作者：花落；MIT License。候选顺序按微信 8.0.72、8.0.70、8.0.68 依次回退。
    public static final String Q1_8072 = "u01.q1";
    public static final String Q1 = "hz0.q1";
    public static final String Q1_8068 = "px0.q1";
    public static final String[] Q1_CANDIDATES = new String[]{Q1_8072, Q1, Q1_8068};
    public static final String R1_8072 = "u01.r1";
    public static final String R1 = "hz0.r1";
    public static final String R1_8068 = "px0.r1";
    public static final String[] R1_CANDIDATES = new String[]{R1_8072, R1, R1_8068};
    public static final String MESSAGE_INFO_8072 = "com.tencent.mm.storage.f9";
    public static final String MESSAGE_INFO = "com.tencent.mm.storage.y8";
    public static final String MESSAGE_INFO_8068 = "com.tencent.mm.storage.f8";
    public static final String[] MESSAGE_INFO_CANDIDATES = new String[]{MESSAGE_INFO_8072, MESSAGE_INFO, MESSAGE_INFO_8068};
    public static final String CONTACT_INFO = "com.tencent.mm.storage.a3";
    public static final String CONTACT_STORAGE = "com.tencent.mm.storage.l3";
    public static final String MESSAGE_STORAGE_8072 = "com.tencent.mm.storage.h9";
    public static final String MESSAGE_STORAGE = "com.tencent.mm.storage.h8";
    public static final String[] MESSAGE_STORAGE_CANDIDATES = new String[]{MESSAGE_STORAGE_8072, MESSAGE_STORAGE};
    public static final String MESSAGE_STORAGE_INSERT_HELPER_8072 = "az0.w9";
    public static final String MESSAGE_STORAGE_INSERT_HELPER = "ox0.v9";
    public static final String[] MESSAGE_STORAGE_INSERT_HELPER_CANDIDATES =
        new String[]{MESSAGE_STORAGE_INSERT_HELPER_8072, MESSAGE_STORAGE_INSERT_HELPER};
    public static final String ADD_MSG = "com.tencent.mm.modelbase.p0";
    public static final String STORAGE_DISPATCHER = "xv0.t9";
    public static final String MESSAGE_DISPATCHER = "xv0.wc";
    public static final String EVENT = "com.tencent.mm.sdk.event.IEvent";
    public static final String SEND_DISPATCH = "fo1.g";
    public static final String NET_SCENE_SEND_8072 = "u01.r0";
    public static final String NET_SCENE_SEND = "hz0.r0";
    public static final String NET_SCENE_SEND_8068 = "px0.r0";
    public static final String[] NET_SCENE_SEND_CANDIDATES =
        new String[]{NET_SCENE_SEND_8072, NET_SCENE_SEND, NET_SCENE_SEND_8068};
    public static final String LUCKY_MONEY_UI = "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNewReceiveUI";
    public static final String TRANSFER_UI = "com.tencent.mm.plugin.subapp.ui.friend.FMessageTransferUI";
    public static final String APP_BRAND_UI = "com.tencent.mm.plugin.appbrand.ui.AppBrandUI";
    public static final String[] APP_BRAND_UI_SLOTS = new String[]{
        "com.tencent.mm.plugin.appbrand.ui.AppBrandUI00",
        "com.tencent.mm.plugin.appbrand.ui.AppBrandUI01",
        "com.tencent.mm.plugin.appbrand.ui.AppBrandUI02",
        "com.tencent.mm.plugin.appbrand.ui.AppBrandUI03",
        "com.tencent.mm.plugin.appbrand.ui.AppBrandUI04"
    };
    public static final String WALLET_COLLECT_QR_CODE_UI =
        "com.tencent.mm.plugin.collect.ui.WalletCollectQrCodeUI";
    public static final String QR_REWARD_MAIN_UI =
        "com.tencent.mm.plugin.collect.reward.ui.QrRewardMainUI";
    public static final String LAUNCHER_UI = "com.tencent.mm.ui.LauncherUI";
    public static final String WCDB_DATABASE = "com.tencent.wcdb.database.SQLiteDatabase";
    public static final String MESSAGE_TABLE = "message";

    private HookTargets() {
    }
}
