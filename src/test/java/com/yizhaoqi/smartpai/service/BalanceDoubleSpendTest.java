package com.yizhaoqi.smartpai.service;

import com.yizhaoqi.smartpai.config.UsageQuotaProperties;
import com.yizhaoqi.smartpai.exception.InsufficientBalanceException;
import com.yizhaoqi.smartpai.service.UsageQuotaService.TokenReservation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 回归测试：余额模式必须"原子预扣"，且结算不能二次扣费。
 *
 * <p>旧实现预检只读余额、真正扣费在结算阶段，并发请求可同时通过预检，
 * 最终把余额扣成负数（双花）。
 */
@ExtendWith(MockitoExtension.class)
class BalanceDoubleSpendTest {

    private static final String USER = "3";

    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private UserTokenService userTokenService;

    private UsageBalanceQuotaService service;

    @BeforeEach
    void setUp() {
        service = new UsageBalanceQuotaService(stringRedisTemplate, new UsageQuotaProperties(), userTokenService);
    }

    @Test
    @DisplayName("原子预扣失败时抛余额不足，不返回可用额度")
    void reserveFailsWhenAtomicReserveRejects() {
        when(userTokenService.tryReserveTokens("llm", USER, 1500)).thenReturn(false);
        when(userTokenService.getLlmTokenBalance(USER)).thenReturn(1000L);

        assertThrows(InsufficientBalanceException.class,
                () -> service.reserveLlmTokens(USER, 1000, 500));
    }

    @Test
    @DisplayName("预扣成功时返回带预留额度的 reservation")
    void reserveReturnsReservationWithReservedTokens() {
        when(userTokenService.tryReserveTokens("llm", USER, 1500)).thenReturn(true);

        TokenReservation reservation = service.reserveLlmTokens(USER, 1000, 500);

        assertEquals(1500L, reservation.reservedTokens());
        assertEquals("llm", reservation.scope());
    }

    @Test
    @DisplayName("结算按实际用量多退少补，且不会二次扣费")
    void settleAdjustsOnceWithoutDoubleCharge() {
        when(userTokenService.tryReserveTokens("llm", USER, 1500)).thenReturn(true);

        TokenReservation reservation = service.reserveLlmTokens(USER, 1000, 500);
        service.settleReservation(reservation, 800);

        verify(userTokenService).adjustReservedTokens("llm", USER, 1500, 800);
        verify(userTokenService).recordConsumedTokens("llm", USER, 800);
        verify(userTokenService, never()).consumeLlmTokens(anyString(), anyInt());
    }

    @Test
    @DisplayName("请求失败时释放预扣，额度不被白扣")
    void abortReleasesReservation() {
        when(userTokenService.tryReserveTokens("llm", USER, 1500)).thenReturn(true);

        TokenReservation reservation = service.reserveLlmTokens(USER, 1000, 500);
        service.abortReservation(reservation);

        verify(userTokenService).releaseReservedTokens("llm", USER, 1500);
    }
}
