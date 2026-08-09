package com.cherry.session;

import com.cherry.framework.api.LoginUser;
import com.cherry.framework.api.TokenResult;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.security.session.redis.CompositeTokenCache;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * §4.4 多实例撤销时效冒烟（redis 模式）：两个 {@link CompositeTokenCache} 实例共享同一 L2 RedisTemplate、
 * 各持独立 L1 微缓存，模拟两 app 实例。验 kick 跨实例收敛 ≤5s：
 * <ul>
 *   <li>A 签发 token -> A 的 L1 + 共享 L2；B 读命中 L2（证明 L2 跨实例共享）。</li>
 *   <li>B evict（踢人）-> B 的 L1 remove + L2 unlink（跨实例即时删 L2）；B 侧即 miss。</li>
 *   <li>A 侧 L1 仍残留（≤5s stale 窗口，§4.4 文档的"非即时"边界）。</li>
 *   <li>A 的 L1 至 TTL(5s) 过期 -> miss -> L2 miss -> null（≤5s 收敛，§4.4 上界）。</li>
 * </ul>
 * 不验 pub/sub 即时清（PLAN §4.4 标注"可选"、本仓未引），仅验 L1 TTL 收敛。
 * 需真实 Redis（flow tier，192.168.100.109:6379）；无需 MySQL（仅缓存层，不经 DB）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.cache.type=redis"})
@ActiveProfiles("dev")
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "true")
class CherryMultiInstanceRevocationFlowTest {

    @Autowired
    @Qualifier("tokenResultRedisTemplate")
    RedisTemplate<String, TokenResult> redisTemplate;

    @Test
    void cross_instance_revocation_converges_within_l1_ttl() throws InterruptedException {
        // 两实例：共享 L2 RedisTemplate、独立 L1 map（模拟两 app 进程）
        CompositeTokenCache instanceA = new CompositeTokenCache(redisTemplate);
        CompositeTokenCache instanceB = new CompositeTokenCache(redisTemplate);

        String tokenId = "smoke-multi-" + System.nanoTime();
        LoginUser loginUser = new LoginUser(UserContext.systemScope(), tokenId, "refresh-" + tokenId,
                Instant.now().plusSeconds(7200));

        // A 签发：A 的 L1 + 共享 L2
        instanceA.put(tokenId, loginUser);
        assertThat(instanceA.get(tokenId)).as("A 命中本地 L1").isNotNull();

        // B 读命中 L2（A 写入的）-> L2 跨实例共享
        assertThat(instanceB.get(tokenId)).as("B miss L1 -> 命中共享 L2").isNotNull();

        // B 踢人：B 的 L1 remove + L2 unlink（跨实例即时删 L2）
        instanceB.evict(tokenId);
        assertThat(instanceB.get(tokenId)).as("B 侧 evict 后 miss->L2 miss").isNull();

        // A 侧 L1 仍残留（≤5s stale 窗口，§4.4 文档边界：他实例非即时、靠 L1 TTL 收敛）
        assertThat(instanceA.get(tokenId))
                .as("L1 stale 窗口（≤5s）内 A 仍命中本地 L1（非 pub/sub 即时清）")
                .isNotNull();

        // §4.4 收敛上界：A 的 L1 至 TTL(5s) 过期 -> miss -> L2 miss -> null（≤5s，+buffer 防抖）
        long deadline = System.currentTimeMillis() + 7_000L;
        boolean converged = false;
        while (System.currentTimeMillis() < deadline) {
            if (instanceA.get(tokenId) == null) {
                converged = true;
                break;
            }
            Thread.sleep(300);
        }
        assertThat(converged)
                .as("踢人后他实例 L1 ≤5s 过期收敛（§4.4 撤销收敛上界，+2s buffer）")
                .isTrue();
        assertThat(instanceA.get(tokenId)).as("收敛后 A 侧 miss").isNull();
    }
}
