/*
 * WeChat 8.0.68 payment/collection receive test.
 *
 * Author: 花落
 * License: MIT
 *
 * Goals:
 *   1. Detect Java message pipeline paymsg XML: type=49 + <sysmsg type="paymsg">.
 *   2. Parse paymsg fields with WeChat's XML helper aa.d(...).
 *   3. Probe Kinda collection callbacks: KCollectPayerMsgCallback.call.
 *   4. Probe libkinda_android.so native payment/collection hot points.
 *
 * Usage:
 *   frida -U -n com.tencent.mm -l frida/payment/frida_pay_receive_test.js
 *   frida -U -f com.tencent.mm -l frida/payment/frida_pay_receive_test.js
 */
'use strict';

const LIB_KINDA = 'libkinda_android.so';

const nativeOffsets = [
  { tag: 'HK-OFFLINE-XML', offset: 0x77DF34, name: 'notifyHKOfflineNewXml' },
  { tag: 'OFFLINE-DISPATCH', offset: 0xAB0834, name: 'OfflineUseCase dispatch' },
  { tag: 'PAYMSG-HANDLER', offset: 0xBE9628, name: 'paymsg handler' },
  { tag: 'CASHIER-CMD', offset: 0xA70B24, name: 'handleShowCashierCmd' },
  { tag: 'PAYER-LIST', offset: 0x8519F4, name: 'notifyPayerMsgListUpdate' },
  { tag: 'PAYER-LIST2', offset: 0x833828, name: 'notifyPayerMsgListUpdate(refresh_type)' },
  { tag: 'CASHIER-MSG', offset: 0xA77EA0, name: 'handleShowCashierWithCashierMsgInfo' }
];

const state = {
  javaReady: false,
  nativeReady: false,
  hitCount: 0,
  lastFingerprint: '',
  lastAt: 0
};

function now() {
  return new Date().toISOString().replace('T', ' ').replace('Z', '');
}

function log(tag, msg) {
  const line = `[${now()}] [${tag}] ${msg}`;
  console.log(line);
  try {
    send({ type: tag, line: line });
  } catch (_) {
  }
}

function trim(v, maxLen) {
  const text = String(v == null ? '' : v).replace(/\s+/g, ' ').trim();
  const limit = maxLen || 360;
  return text.length > limit ? text.substring(0, limit) + '...' : text;
}

function shouldEmit(fingerprint) {
  const ts = Date.now();
  if (state.lastFingerprint === fingerprint && ts - state.lastAt < 1200) {
    return false;
  }
  state.lastFingerprint = fingerprint;
  state.lastAt = ts;
  return true;
}

function safeField(obj, name) {
  try {
    const value = obj[name].value;
    return value == null ? '' : String(value);
  } catch (_) {
    return '';
  }
}

function safeCall(obj, name) {
  try {
    if (obj[name]) {
      const value = obj[name]();
      return value == null ? '' : String(value);
    }
  } catch (_) {
  }
  return '';
}

function extractMessageInfo(msg) {
  if (msg == null) {
    return null;
  }
  const info = {};
  info.talker = safeField(msg, 'field_talker') || safeCall(msg, 'P0') || safeCall(msg, 'getTalker');
  info.content = safeField(msg, 'field_content') || safeCall(msg, 'j') || safeCall(msg, 'getContent');
  info.type = safeField(msg, 'field_type') || safeCall(msg, 'getType');
  info.msgId = safeField(msg, 'field_msgId') || safeCall(msg, 'getMsgId');
  info.createTime = safeField(msg, 'field_createTime') || safeCall(msg, 'getCreateTime');
  return info;
}

function looksLikePaymsg(info) {
  if (!info || !info.content) {
    return false;
  }
  const content = String(info.content);
  const lower = content.toLowerCase();
  return lower.indexOf('paymsg') >= 0 || lower.indexOf('<sysmsg') >= 0 && lower.indexOf('pay') >= 0;
}

function mapGet(map, key) {
  try {
    const v = map.get(key);
    return v == null ? '' : String(v);
  } catch (_) {
    return '';
  }
}

function parsePayXml(content) {
  try {
    const Parser = Java.use('com.tencent.mm.sdk.platformtools.aa');
    const map = Parser.d(String(content), 'sysmsg', null);
    if (map == null) {
      return 'parse=null';
    }
    const parts = [];
    const payType = mapGet(map, '.sysmsg.paymsg.PayMsgType');
    const walletType = mapGet(map, '.sysmsg.paymsg.WalletType');
    const transactionId = mapGet(map, '.sysmsg.paymsg.transcationid')
      || mapGet(map, '.sysmsg.paymsg.transactionid')
      || mapGet(map, '.sysmsg.paymsg.transaction_id');
    const fee = mapGet(map, '.sysmsg.paymsg.fee');
    const feedesc = mapGet(map, '.sysmsg.paymsg.feedesc');
    const payer = mapGet(map, '.sysmsg.paymsg.payer_username')
      || mapGet(map, '.sysmsg.paymsg.payer')
      || mapGet(map, '.sysmsg.paymsg.username');
    const receiver = mapGet(map, '.sysmsg.paymsg.receiver_username')
      || mapGet(map, '.sysmsg.paymsg.receiver');

    if (payType) parts.push('PayMsgType=' + payType);
    if (walletType) parts.push('WalletType=' + walletType);
    if (transactionId) parts.push('transaction=' + transactionId);
    if (fee) parts.push('fee=' + fee);
    if (feedesc) parts.push('feedesc=' + feedesc);
    if (payer) parts.push('payer=' + payer);
    if (receiver) parts.push('receiver=' + receiver);

    try {
      const keys = map.keySet().toArray();
      for (let i = 0; i < keys.length && parts.length < 18; i++) {
        const key = String(keys[i]);
        if (key.indexOf('paymsg') < 0) continue;
        if (key.endsWith('PayMsgType') || key.endsWith('WalletType')) continue;
        const value = mapGet(map, key);
        if (!value) continue;
        const shortKey = key.substring(key.lastIndexOf('.') + 1);
        const exists = parts.some(function (item) {
          return item.indexOf(shortKey + '=') === 0;
        });
        if (!exists) {
          parts.push(shortKey + '=' + trim(value, 120));
        }
      }
    } catch (_) {
    }
    return parts.length > 0 ? parts.join(' | ') : 'parse=empty';
  } catch (e) {
    return 'parse-fail=' + e.message;
  }
}

function emitMessageHit(source, msg) {
  const info = extractMessageInfo(msg);
  if (!looksLikePaymsg(info)) {
    return;
  }
  const summary = parsePayXml(info.content);
  const raw = trim(info.content, 280);
  const fp = [source, info.msgId, info.talker, info.type, raw].join('|');
  if (!shouldEmit(fp)) {
    return;
  }
  state.hitCount++;
  log('PAYMSG-JAVA', `${source} | talker=${trim(info.talker, 120)} | type=${info.type}`
    + ` | msgId=${info.msgId} | createTime=${info.createTime} | ${summary}`);
  log('PAYMSG-RAW', raw);
}

function hookMethodAll(className, methodName, onAfter) {
  try {
    const Cls = Java.use(className);
    const overloads = Cls[methodName].overloads;
    overloads.forEach(function (ov) {
      ov.implementation = function () {
        const args = Array.prototype.slice.call(arguments);
        const ret = ov.call(this, ...args);
        try {
          onAfter.call(this, args, ret, ov);
        } catch (e) {
          log('HOOK-CB-FAIL', `${className}.${methodName}: ${e.message}`);
        }
        return ret;
      };
    });
    log('HOOK', `${className}.${methodName} overloads=${overloads.length}`);
  } catch (e) {
    log('HOOK-FAIL', `${className}.${methodName}: ${e.message}`);
  }
}

function hookJavaMessagePipeline() {
  hookMethodAll('com.tencent.mm.storage.h8', 'U8', function (args) {
    emitMessageHit('h8.U8', args[0]);
  });
  hookMethodAll('com.tencent.mm.storage.h8', 'W8', function (args) {
    emitMessageHit('h8.W8', args[0]);
  });
  hookMethodAll('com.tencent.mm.storage.h8', 'Z8', function (args) {
    emitMessageHit('h8.Z8', args[0]);
  });
  hookMethodAll('xv0.t9', 'n', function (args) {
    emitMessageHit('xv0.t9.n', args[0]);
  });
  hookMethodAll('xv0.wc', 'j', function (args) {
    emitMessageHit('xv0.wc.j', args[0]);
  });
}

function hookCollectPayerCallback() {
  try {
    const Cls = Java.use('com.tencent.kinda.gen.VoidKCollectPayerMsgCallback$CppProxy');
    Cls.call.overloads.forEach(function (ov) {
      ov.implementation = function () {
        const args = Array.prototype.slice.call(arguments);
        log('COLLECT-PAYER', 'VoidKCollectPayerMsgCallback.call args=' + trim(Array.prototype.join.call(args, ' | '), 500));
        return ov.call(this, ...args);
      };
    });
    log('HOOK', 'VoidKCollectPayerMsgCallback$CppProxy.call overloads=' + Cls.call.overloads.length);
  } catch (e) {
    log('HOOK-FAIL', 'KCollectPayerMsgCallback.call: ' + e.message);
  }

  try {
    const Service = Java.use('com.tencent.kinda.gen.KQRCodeCollectionService');
    ['registerPayerMsgRecvListenerImpl', 'registerPayerMsgRecvListener', 'unregisterPayerMsgRecvListener'].forEach(function (name) {
      if (!Service[name]) return;
      Service[name].overloads.forEach(function (ov) {
        ov.implementation = function () {
          const args = Array.prototype.slice.call(arguments);
          log('COLLECT-SERVICE', name + ' args=' + trim(Array.prototype.join.call(args, ' | '), 500));
          return ov.call(this, ...args);
        };
      });
      log('HOOK', 'KQRCodeCollectionService.' + name + ' overloads=' + Service[name].overloads.length);
    });
  } catch (e) {
    log('HOOK-FAIL', 'KQRCodeCollectionService: ' + e.message);
  }
}

function hookTenpayCallbacks() {
  try {
    const Cls = Java.use('com.tencent.kinda.gen.TenpayCgiCallback$CppProxy');
    ['native_onSuccess', 'native_onError', 'onSuccess', 'onError'].forEach(function (name) {
      if (!Cls[name]) return;
      Cls[name].overloads.forEach(function (ov) {
        ov.implementation = function () {
          const args = Array.prototype.slice.call(arguments);
          log('TENPAY-CGI', name + ' args=' + trim(Array.prototype.join.call(args, ' | '), 500));
          return ov.call(this, ...args);
        };
      });
      log('HOOK', 'TenpayCgiCallback.' + name + ' overloads=' + Cls[name].overloads.length);
    });
  } catch (e) {
    log('HOOK-FAIL', 'TenpayCgiCallback: ' + e.message);
  }
}

function hookNativeKinda(base) {
  nativeOffsets.forEach(function (item) {
    try {
      const addr = base.add(item.offset);
      Interceptor.attach(addr, {
        onEnter(args) {
          log(item.tag, item.name + ' enter args=' + args[0] + ',' + args[1] + ',' + args[2]);
        },
        onLeave(retval) {
          log(item.tag, item.name + ' leave ret=' + retval);
        }
      });
      log('HOOK', `${item.name} @ ${addr} (+0x${item.offset.toString(16)})`);
    } catch (e) {
      log('HOOK-FAIL', `${item.name}: ${e.message}`);
    }
  });
  state.nativeReady = true;
}

function waitAndHookNative() {
  let tries = 0;
  const timer = setInterval(function () {
    tries++;
    const base = Module.findBaseAddress(LIB_KINDA);
    if (base) {
      clearInterval(timer);
      log('INIT', LIB_KINDA + ' base=' + base);
      hookNativeKinda(base);
    } else if (tries === 1 || tries % 5 === 0) {
      log('WAIT', LIB_KINDA + ' not loaded yet tries=' + tries);
    }
  }, 1000);
}

function main() {
  log('INIT', 'payment receive test starting');
  Java.perform(function () {
    state.javaReady = true;
    log('INIT', 'Java VM ready');
    hookJavaMessagePipeline();
    hookCollectPayerCallback();
    hookTenpayCallbacks();
  });
  waitAndHookNative();
  log('READY', 'trigger payment/collection events and watch PAYMSG-JAVA, COLLECT-PAYER, PAYER-LIST tags');
}

rpc.exports = {
  ping: function () {
    return 'ok javaReady=' + state.javaReady + ' nativeReady=' + state.nativeReady + ' hitCount=' + state.hitCount;
  },
  stats: function () {
    return JSON.stringify(state);
  }
};

setImmediate(main);
