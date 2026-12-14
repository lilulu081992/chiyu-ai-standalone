#!/usr/bin/env node
/**
 * 模拟语音网关呼入，联调 AI 电话客服。
 *
 * 把 19243092204 这类门店号码作为 caller 传给 /ws/media，
 * 收到开场白后发送一句文本，打印 AI 的业务回复与 TTS 事件。
 * 本地 local profile 默认允许匿名媒体连接，不需要真实电话线路。
 *
 * 用法（Node 22+，自带 WebSocket）：
 *   node tools/mock-call.mjs
 *   node tools/mock-call.mjs --caller 19243092204 --text "明天上午能约洗牙吗"
 *   node tools/mock-call.mjs --base ws://127.0.0.1:8080 --tenant 1001 --token dev-token
 */

const argv = process.argv.slice(2);
const opts = {};
for (let i = 0; i < argv.length; i += 1) {
  const item = argv[i];
  if (item.startsWith('--')) {
    const key = item.slice(2);
    const next = argv[i + 1];
    if (next && !next.startsWith('--')) {
      opts[key] = next;
      i += 1;
    } else {
      opts[key] = 'true';
    }
  }
}

const base = opts.base || 'ws://localhost:8080';
const tenantId = opts.tenant || '1001';
const caller = opts.caller || '19243092204';
const token = opts.token || '';
const text = opts.text || '洗牙多少钱';
const waitMs = Number(opts.wait || 10000);

let url = `${base}/ws/media?tenantId=${encodeURIComponent(tenantId)}&caller=${encodeURIComponent(caller)}`;
if (token) {
  url += `&token=${encodeURIComponent(token)}`;
}

console.log(`[连接] ${url}`);

const socket = new WebSocket(url);
socket.binaryType = 'arraybuffer';

let ready = false;
let sent = false;
let gotReply = false;
let audioBytes = 0;
let done = false;

const timer = setTimeout(() => {
  console.log(`[超时] ${waitMs}ms 内未完成，确认后端已启动、tenantId 正确、媒体鉴权通过`);
  finish(1);
}, waitMs);

function finish(code = 0) {
  if (done) return;
  done = true;
  clearTimeout(timer);
  if (audioBytes > 0) {
    console.log(`[音频] 收到 TTS 音频共 ${audioBytes} 字节`);
  } else if (sent) {
    console.log('[音频] 未收到 TTS 音频（本地 speech=mock 属正常）');
  }
  try {
    socket.close();
  } catch (ignored) {
    // 已关闭
  }
  setTimeout(() => process.exit(code), 100);
}

socket.addEventListener('open', () => {
  console.log('[连接] 成功，等待开场白…');
});

socket.addEventListener('message', (event) => {
  if (typeof event.data !== 'string') {
    audioBytes += event.data?.byteLength ?? event.data?.size ?? 0;
    return;
  }
  console.log(`[下行] ${event.data}`);

  let message;
  try {
    message = JSON.parse(event.data);
  } catch (ignored) {
    return;
  }

  if (message.type === 'ready') {
    ready = true;
    return;
  }

  // 等开场白 TTS 播完再上行，贴近真实网关：避免 AI 听到自己说话
  if (ready && !sent && message.type === 'tts_end') {
    const payload = JSON.stringify({ type: 'text', text });
    socket.send(payload);
    sent = true;
    console.log(`[上行] ${payload}`);
    return;
  }

  if (message.type === 'reply') {
    gotReply = true;
  }
  if (gotReply && (message.type === 'tts_end' || message.type === 'error')) {
    finish(message.type === 'error' ? 1 : 0);
  }
});

socket.addEventListener('error', () => {
  console.log('[错误] 连接失败或已被网关关闭');
  finish(1);
});

socket.addEventListener('close', () => finish(0));
