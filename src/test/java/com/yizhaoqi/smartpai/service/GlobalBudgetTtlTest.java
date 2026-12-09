package com.yizhaoqi.smartpai.service;

import com.yizhaoqi.smartpai.config.UsageQuotaProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 回归测试：全局预算预占必须走 Lua 原子脚本（INCRBY + 按需 EXPIRE）。
 *
 * <p>旧实现"先 INCR、首次才 EXPIRE"存在永久丢 TTL 的风险：一旦那次 EXPIRE 失败，
 * key 永不过期，累计超限后全站永久 429。这里保证代码路径不再使用裸 increment。
 */
class GlobalBudgetTtlTest {

    @Test
    @DisplayName("预占通过 Lua 脚本完成，不再使用裸 INCR + 单独 EXPIRE")
    @SuppressWarnings("unchecked")
    void reserveUsesAtomicLuaScript() {
        StringRedisTemplate template = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(valueOps);
        when(template.execute(any(RedisScript.class), anyList(), anyString(), anyString()))
                .thenReturn(100L);

        UsageQuotaService service = new UsageQuotaService(template, new UsageQuotaProperties());
        Long total = service.incrementGlobalBudget("budget:llm:global:minute", 100, 60);

        assertEquals(100L, total);
        verify(template).execute(any(RedisScript.class), eq(List.of("budget:llm:global:minute")),
                eq("100"), eq("60"));
        // 关键：不再走"先 INCR、再单独 EXPIRE"的非原子路径
        verify(valueOps, never()).increment(anyString(), eq(100L));
        verify(template, never()).expire(anyString(), eq(60L), any());
    }
}
