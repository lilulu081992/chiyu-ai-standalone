package com.chiyu.wxmp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 微信公众号服务器回调。
 * <p>
 * 这个接口必须在<b>公网 80/443</b> 上可直接访问（nginx 反代到 admin-api 即可），
 * 且<b>不能要求登录</b>——微信服务器不会带我们的令牌。所以它被 {@code WebConfig}
 * 放行在鉴权之外，安全性由下面的 sha1 签名校验承担（{@code chiyu.wx-mp.token}）。
 * <p>
 * 只支持<b>明文模式</b>。公众号后台「服务器配置」里消息加解密方式请选「明文模式」；
 * 选了安全模式时微信下发的报文是加密的，拿不到 openid，这里会记一条告警并返回空串
 * （微信不会重试，负责人表现为"发了没反应"，比反复报错更容易排查）。
 */
@RestController
@RequestMapping("/api/v1/wx/mp")
public class WxMpCallbackController {

    private static final Logger log = LoggerFactory.getLogger(WxMpCallbackController.class);

    private final WxMpProperties props;
    private final WxMpMessageService messageService;

    public WxMpCallbackController(WxMpProperties props, WxMpMessageService messageService) {
        this.props = props;
        this.messageService = messageService;
    }

    /** 公众号后台点「提交」时的接入校验：签名通过就原样回 echostr */
    @GetMapping("/callback")
    public ResponseEntity<String> verify(@RequestParam(required = false) String signature,
                                         @RequestParam(required = false) String timestamp,
                                         @RequestParam(required = false) String nonce,
                                         @RequestParam(required = false) String echostr) {
        if (!props.callbackReady()) {
            log.warn("公众号回调被调用，但 chiyu.wx-mp.token 未配置，无法验签");
            return ResponseEntity.ok("");
        }
        if (!WxMpClient.verifySignature(props.getToken(), timestamp, nonce, signature)) {
            log.warn("公众号回调验签失败，已拒绝");
            return ResponseEntity.ok("");
        }
        return ResponseEntity.ok(echostr == null ? "" : echostr);
    }

    /** 接收消息/事件，返回被动回复 XML */
    @PostMapping(value = "/callback", produces = "text/xml; charset=UTF-8")
    public ResponseEntity<String> receive(@RequestParam(required = false) String signature,
                                          @RequestParam(required = false) String timestamp,
                                          @RequestParam(required = false) String nonce,
                                          @RequestBody(required = false) String body) {
        if (!props.callbackReady()) {
            return ResponseEntity.ok("");
        }
        if (!WxMpClient.verifySignature(props.getToken(), timestamp, nonce, signature)) {
            log.warn("公众号消息验签失败，已拒绝");
            return ResponseEntity.ok("");
        }
        if (body == null || body.isBlank()) {
            return ResponseEntity.ok("");
        }
        if (body.contains("<Encrypt>")) {
            log.warn("公众号回调报文是加密的：请把后台「消息加解密方式」改为明文模式，否则无法读取 openid");
            return ResponseEntity.ok("");
        }

        Map<String, String> msg = parseXml(body);
        String openid = msg.getOrDefault("FromUserName", "");
        String toUser = msg.getOrDefault("ToUserName", "");
        String msgType = msg.getOrDefault("MsgType", "");
        String reply;
        try {
            reply = messageService.handle(openid,
                    msgType,
                    msg.get("Content"),
                    msg.get("Event"),
                    msg.get("EventKey"));
        } catch (RuntimeException e) {
            // 回调里抛异常会让微信重试 3 次，负责人收到重复消息；这里吞掉并回空串
            log.error("处理公众号消息失败 openid={}：{}", mask(openid), e.getMessage(), e);
            return ResponseEntity.ok("");
        }

        if (reply == null || reply.isBlank()) {
            return ResponseEntity.ok("");
        }
        return ResponseEntity.ok()
                .contentType(MediaType.valueOf("text/xml; charset=UTF-8"))
                .body(textReply(toUser, openid, reply));
    }

    private static String textReply(String toUser, String fromUser, String content) {
        return "<xml>"
                + "<ToUserName><![CDATA[" + cdata(toUser) + "]]></ToUserName>"
                + "<FromUserName><![CDATA[" + cdata(fromUser) + "]]></FromUserName>"
                + "<CreateTime>" + (System.currentTimeMillis() / 1000) + "</CreateTime>"
                + "<MsgType><![CDATA[text]]></MsgType>"
                + "<Content><![CDATA[" + cdata(content) + "]]></Content>"
                + "</xml>";
    }

    /** CDATA 里不能出现 ]]>，否则报文直接非法 */
    private static String cdata(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("]]>", "]]&gt;");
    }

    private static Map<String, String> parseXml(String xml) {
        Map<String, String> map = new HashMap<>();
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            // 关掉外部实体，防 XXE（回调报文来自外部，必须当不可信输入处理）
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            for (String key : new String[]{"ToUserName", "FromUserName", "MsgType", "Content",
                    "Event", "EventKey", "CreateTime"}) {
                NodeList nodes = doc.getElementsByTagName(key);
                if (nodes.getLength() > 0) {
                    map.put(key, nodes.item(0).getTextContent());
                }
            }
        } catch (Exception e) {
            log.warn("解析公众号报文失败：{}", e.getMessage());
        }
        return map;
    }

    private static String mask(String openid) {
        if (openid == null || openid.length() <= 8) {
            return "***";
        }
        return openid.substring(0, 4) + "***" + openid.substring(openid.length() - 4);
    }
}
