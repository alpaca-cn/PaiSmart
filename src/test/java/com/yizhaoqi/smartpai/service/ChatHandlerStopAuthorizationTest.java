package com.yizhaoqi.smartpai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yizhaoqi.smartpai.config.ChatDeadlineProperties;
import com.yizhaoqi.smartpai.service.citation.CitationVerificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 回归测试：停止生成必须校验归属（IDOR 修复）。
 *
 * <p>安全要求：拿到别人的 generationId 不能停掉别人的回答。
 */
@ExtendWith(MockitoExtension.class)
class ChatHandlerStopAuthorizationTest {

    @Mock
    private RedisTemplate<String, String> redisTemplate;
    @Mock
    private HybridSearchService searchService;
    @Mock
    private LlmProviderRouter llmProviderRouter;
    @Mock
    private RateLimitService rateLimitService;
    @Mock
    private ConversationService conversationService;
    @Mock
    private ChatGenerationStateService chatGenerationStateService;
    @Mock
    private ChatSessionRegistry chatSessionRegistry;
    @Mock
    private AgentToolRegistry agentToolRegistry;
    @Mock
    private CitationVerificationService citationVerificationService;
    @Mock
    private ThreadPoolTaskExecutor chatMonitorExecutor;

    private ChatHandler chatHandler;

    @BeforeEach
    void setUp() {
        chatHandler = new ChatHandler(
                redisTemplate,
                searchService,
                llmProviderRouter,
                rateLimitService,
                conversationService,
                chatGenerationStateService,
                chatSessionRegistry,
                agentToolRegistry,
                citationVerificationService,
                new ObjectMapper(),
                chatMonitorExecutor,
                new ChatDeadlineProperties());
    }

    @Test
    @DisplayName("攻击者用他人的 generationId 停止生成：被拒且不取消任务")
    void rejectStopFromAnotherUser() {
        when(chatGenerationStateService.getGeneration("gen-owner"))
                .thenReturn(Optional.of(snapshot("gen-owner", "owner")));

        chatHandler.stopResponse("attacker", "gen-owner");

        verify(chatGenerationStateService, never()).markCancelled(anyString());
        verify(chatSessionRegistry).sendJsonToUser(eq("attacker"),
                argThat(payload -> Integer.valueOf(403).equals(payload.get("code"))));
    }

    @Test
    @DisplayName("本人停止自己的生成：正常取消")
    void allowStopByOwner() {
        when(chatGenerationStateService.getGeneration("gen-owner"))
                .thenReturn(Optional.of(snapshot("gen-owner", "owner")));

        chatHandler.stopResponse("owner", "gen-owner");

        verify(chatGenerationStateService).markCancelled("gen-owner");
        verify(chatSessionRegistry).sendJsonToUser(eq("owner"),
                argThat(payload -> "stop".equals(payload.get("type"))));
    }

    @Test
    @DisplayName("生成已结束/不存在：静默忽略，不影响任何任务")
    void ignoreUnknownGeneration() {
        when(chatGenerationStateService.getGeneration("gen-gone")).thenReturn(Optional.empty());

        chatHandler.stopResponse("owner", "gen-gone");

        verify(chatGenerationStateService, never()).markCancelled(anyString());
    }

    private static ChatGenerationStateService.GenerationSnapshot snapshot(String generationId, String userId) {
        return new ChatGenerationStateService.GenerationSnapshot(
                generationId,
                userId,
                "conv-1",
                "问题",
                ChatGenerationStateService.GenerationStatus.STREAMING,
                "",
                "2026-12-08T00:00:00",
                "2026-12-08T00:00:00",
                null,
                Map.of());
    }
}
