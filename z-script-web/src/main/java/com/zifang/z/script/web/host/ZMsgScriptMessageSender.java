package com.zifang.z.script.web.host;

import com.zifang.z.msg.client.ZMsgClient;
import com.zifang.z.msg.client.ZMsgClientFactory;
import com.zifang.z.script.engine.messaging.ScriptMessageSender;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 脚本发消息的宿主实现：用 {@code z-msg-client} 打消息中心的直发端点。
 * <p>
 * <b>AK 放环境变量</b>（{@code Z_MSG_CLIENT_API_KEY}），不进仓库、不进脚本正文、不进日志。
 * 脚本里只写「发给谁、发什么」，凭据这一层留在这里。
 * <p>
 * <b>base-url 留空就是自指</b>（本进程自己）：all-in-one 里 z-msg 与宿主同进程，
 * 打自己不需要过网关；独立部署时填消息中心的地址。
 */
@Component
public class ZMsgScriptMessageSender implements ScriptMessageSender {

    private static final Logger log = LogManager.getLogger(ZMsgScriptMessageSender.class);

    @Value("${z.msg.client.base-url:}")
    private String baseUrl;

    @Value("${z.msg.client.api-key:}")
    private String apiKey;

    @Value("${server.port:8888}")
    private String serverPort;

    private ZMsgClient client;

    @PostConstruct
    public void init() {
        String url = (baseUrl == null || baseUrl.trim().isEmpty())
                ? "http://127.0.0.1:" + serverPort
                : baseUrl.trim();
        if (apiKey == null || apiKey.trim().isEmpty()) {
            log.warn("[z-msg-client] 未配置 z.msg.client.api-key（环境变量 Z_MSG_CLIENT_API_KEY）"
                    + " ⇒ 脚本里的 msg.send(...) 不可用");
            return;
        }
        this.client = ZMsgClientFactory.remote(url, apiKey.trim());
        log.info("[z-msg-client] 脚本发消息能力就绪，base-url={}", url);
    }

    @Override
    public boolean isAvailable() {
        return client != null;
    }

    @Override
    public String unavailableReason() {
        return client == null ? "宿主未配置 z.msg.client.api-key（环境变量 Z_MSG_CLIENT_API_KEY）" : null;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> send(Map<String, Object> payload) {
        if (client == null) {
            throw new IllegalStateException("当前不能发消息：" + unavailableReason());
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        if (payload != null) {
            body.putAll(payload);
        }
        // 脚本里两种拼法都可能出现，统一成服务端认的 snake_case
        Object userId = body.remove("userId");
        if (userId != null && !body.containsKey("user_id")) {
            body.put("user_id", userId);
        }
        Object linkUrl = body.remove("linkUrl");
        if (linkUrl != null && !body.containsKey("link_url")) {
            body.put("link_url", linkUrl);
        }
        Object bizType = body.remove("bizType");
        if (bizType != null && !body.containsKey("biz_type")) {
            body.put("biz_type", bizType);
        }
        Object idempotencyKey = body.remove("idempotencyKey");
        if (idempotencyKey != null && !body.containsKey("idempotency_key")) {
            body.put("idempotency_key", idempotencyKey);
        }
        return client.sendRaw(body, null);
    }
}
