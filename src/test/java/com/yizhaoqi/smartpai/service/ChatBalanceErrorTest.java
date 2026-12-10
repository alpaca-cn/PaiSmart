package com.yizhaoqi.smartpai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yizhaoqi.smartpai.config.ChatDeadlineProperties;
import com.yizhaoqi.smartpai.exception.InsufficientBalanceException;
import com.yizhaoqi.smartpai.exception.RateLimitExceededException;
import com.yizhaoqi.smartpai.service.citation.CitationVerificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.Map;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * 回归测试：余额不足必须回 402 + action=recharge，而不是被吞成"AI 服务暂时不可用"；
 * 普通限流仍是 429 + retryAfterSeconds。
 */
class ChatBalanceErrorTest {

    private ChatSessionRegistry registry;
    private ChatHandler chatHandler;

    @BeforeEach
    void setUp() {
        registry = mock(ChatSessionRegistry.class);
        chatHandler = new ChatHandler(
                mock(RedisTemplate.class),
                mock(HybridSearchService.class),
                mock(LlmProviderRouter.class),
                mock(RateLimitService.class),
                mock(ConversationService.class),
                mock(ChatGenerationStateService.class),
                registry,
                mock(AgentToolRegistry.class),
                mock(CitationVerificationService.class),
                new ObjectMapper(),
                mock(ThreadPoolTaskExecutor.class),
                new ChatDeadlineProperties());
    }

    @Test
    @DisplayName("余额不足：402 + 引导充值")
    void insufficientBalanceMapsTo402() {
        chatHandler.sendRateLimitMessage("3", "gen-1",
                new InsufficientBalanceException("LLM Token 余额不足，预估需要：100, 当前余额：10"));

        verify(registry).sendJsonToUser(eq("3"), argThat(payload ->
                Integer.valueOf(402).equals(payload.get("code"))
                        && "recharge".equals(payload.get("action"))
                        && payload.get("message").toString().contains("余额不足")));
    }

    @Test
    @DisplayName("普通限流：429 + 重试秒数")
    void rateLimitKeeps429() {
        chatHandler.sendRateLimitMessage("3", "gen-1",
                new RateLimitExceededException("请求过于频繁", 30));

        verify(registry).sendJsonToUser(eq("3"), argThat(payload ->
                Integer.valueOf(429).equals(payload.get("code"))
                        && ((Number) payload.get("retryAfterSeconds")).intValue() == 30));
    }
}
