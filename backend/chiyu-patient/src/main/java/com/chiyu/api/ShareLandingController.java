package com.chiyu.api;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * 短链落地页：在微信里打开 {@code /s/{code}} 即可看到门店小程序码。
 * 自包含单页，不依赖静态资源目录，患者端单独部署也能用；
 * 数据通过同域公开接口拉取，避免跨域与域名配置耦合。
 */
@RestController
public class ShareLandingController {

    @GetMapping(value = "/s/{code}", produces = MediaType.TEXT_HTML_VALUE + ";charset=UTF-8")
    public String landing(@PathVariable String code) {
        String safe = code == null ? "" : code.replaceAll("[^A-Za-z0-9]", "").toUpperCase();
        if (safe.length() < 4 || safe.length() > 16) {
            return page("分享链接无效", "链接格式不正确，请向好友重新索取。");
        }
        return landingPage(safe);
    }

    private String landingPage(String code) {
        return "<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no\">"
                + "<title>齿语口腔 · 到店有礼</title><style>"
                + "*{box-sizing:border-box}body{margin:0;background:#f2f7f7;color:#183230;"
                + "font-family:-apple-system,BlinkMacSystemFont,'PingFang SC','Microsoft YaHei',sans-serif}"
                + ".wrap{max-width:420px;margin:0 auto;padding:28px 20px 40px}"
                + ".card{background:#fff;border:1px solid #e2ecea;border-radius:16px;padding:24px 20px;text-align:center}"
                + "h1{font-size:19px;font-weight:500;margin:0 0 6px}"
                + ".sub{font-size:13px;color:#6b8582;line-height:1.7;margin:0 0 20px}"
                + ".qr{width:220px;height:220px;border:1px solid #e2ecea;border-radius:12px;background:#fafcfc;"
                + "object-fit:contain;margin:0 auto 16px;display:block}"
                + ".tip{font-size:13px;color:#0e8f8d;line-height:1.7;margin:0 0 8px}"
                + ".link{font-size:11px;color:#8aa39f;word-break:break-all;margin-top:14px}"
                + ".err{font-size:13px;color:#a3544a;line-height:1.7}"
                + "</style></head><body><div class=\"wrap\"><div class=\"card\" id=\"card\">"
                + "<h1>齿语口腔 · 到店有礼</h1><p class=\"sub\" id=\"msg\">正在加载邀请信息…</p>"
                + "</div></div><script>"
                + "fetch('/api/v1/public/patient/share/" + code + "').then(function(r){return r.json()})"
                + ".then(function(res){var d=res.data;if(!d){throw new Error('链接已失效')}"
                + "var c=document.getElementById('card');"
                + "c.innerHTML='<h1>'+esc(d.storeName||'齿语口腔')+'</h1>'"
                + "+'<p class=\"sub\">好友邀请你到店领取福利<br>长按识别下方小程序码，进入小程序查看积分与代金券</p>'"
                + "+(d.qrImageBase64?('<img class=\"qr\" alt=\"门店小程序码\" src=\"data:'+esc(d.qrMimeType||'image/png')"
                + ";base64,'+d.qrImageBase64+'\">'):('<p class=\"err\">'+(esc(d.qrError||'小程序码暂不可用'))+'</p>'))"
                + "+'<p class=\"tip\">扫一扫或长按识别 · 到店出示权益码即可核销</p>'"
                + "+'<p class=\"link\">' + esc(d.shortUrl||'') + '</p>';"
                + "}).catch(function(e){document.getElementById('msg').textContent='邀请信息加载失败：'+(e.message||'请稍后重试')});"
                + "function esc(s){return String(s==null?'':s).replace(/[&<>\"']/g,function(m){"
                + "return {'&':'&amp;','<':'&lt;','>':'&gt;','\"':'&quot;',\"'\":'&#39;'}[m]})}"
                + "</script></body></html>";
    }

    private String page(String title, String message) {
        return "<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>" + title + "</title></head><body style=\"font-family:sans-serif;padding:32px;"
                + "text-align:center;color:#183230\"><h1 style=\"font-size:18px\">" + title + "</h1>"
                + "<p style=\"font-size:14px;color:#6b8582\">" + message + "</p></body></html>";
    }
}
