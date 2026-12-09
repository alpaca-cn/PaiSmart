package com.yizhaoqi.smartpai.handler;

import com.yizhaoqi.smartpai.service.ChatHandler;
import com.yizhaoqi.smartpai.service.ChatSessionRegistry;
import com.yizhaoqi.smartpai.utils.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 回归测试：WebSocket 连接建立后，token 过期或被登出吊销时必须拒绝业务消息。
 *
 * <p>WebSocket 只在握手时鉴权一次，若不逐条消息重校验，用户登出后旧连接仍能继续提问。
 */
@ExtendWith(MockitoExtension.class)
class ChatWebSocketAuthTest {

    private static final String TOKEN = "token-abc";
    private static final String CHAT_FRAME =
            "{\"type\":\"chat\",\"message\":\"你好\",\"conversationId\":\"conv-1\"}";

    @Mock
    private ChatHandler chatHandler;
    @Mock
    private JwtUtils jwtUtils;
    @Mock
    private ChatSessionRegistry chatSessionRegistry;

    private ChatWebSocketHandler handler;
    private WebSocketSession session;

    @BeforeEach
    void setUp() throws Exception {
        handler = new ChatWebSocketHandler(chatHandler, jwtUtils, chatSessionRegistry);
        session = mock(WebSocketSession.class);
        // 心跳路径不会走到日志分支，getId 不必强制被调用
        lenient().when(session.getId()).thenReturn("s-1");
        when(session.getUri()).thenReturn(new URI("ws://localhost:8081/chat/" + TOKEN));
    }

    @Test
    @DisplayName("token 已失效时发聊天消息：拒绝、不进入业务、关闭连接")
    void rejectChatWhenTokenInvalid() throws Exception {
        when(jwtUtils.extractUserIdFromToken(TOKEN)).thenReturn("3");
        when(jwtUtils.validateToken(TOKEN)).thenReturn(false);

        handler.handleTextMessage(session, new TextMessage(CHAT_FRAME));

        verify(chatHandler, never()).processMessage(anyString(), anyString(), any(), anyString());
        verify(session).close(CloseStatus.POLICY_VIOLATION);
    }

    @Test
    @DisplayName("token 有效时发聊天消息：正常进入业务处理")
    void allowChatWhenTokenValid() throws Exception {
        when(jwtUtils.extractUserIdFromToken(TOKEN)).thenReturn("3");
        when(jwtUtils.validateToken(TOKEN)).thenReturn(true);

        handler.handleTextMessage(session, new TextMessage(CHAT_FRAME));

        verify(chatHandler).processMessage(eq("3"), eq("你好"), eq(session), eq("conv-1"));
        verify(session, never()).close(any());
    }

    @Test
    @DisplayName("心跳不触发 token 校验，仍正常回 pong（避免每 20 秒打一次 Redis）")
    void heartbeatDoesNotValidateToken() throws Exception {
        when(jwtUtils.extractUserIdFromToken(TOKEN)).thenReturn("3");

        handler.handleTextMessage(session, new TextMessage("__chat_ping__"));

        ArgumentCaptor<WebSocketMessage<?>> captor = ArgumentCaptor.forClass(WebSocketMessage.class);
        verify(session).sendMessage(captor.capture());
        assertEquals("__chat_pong__", captor.getValue().getPayload());
        verify(jwtUtils, never()).validateToken(anyString());
        verify(session, never()).close(any());
    }
}
