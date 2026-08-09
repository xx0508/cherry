package com.cherry.framework.security.session.redis;

import com.cherry.framework.api.TokenResult;
import com.cherry.framework.security.login.LoginFailCounter;
import com.cherry.framework.security.session.TokenReverseIndex;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.Cache;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * redis 缓存模式装配（§4.1/§4.2，P2b-2）。
 *
 * <p><b>类级隔离</b>（§4.2/§4.3）：{@code @ConditionalOnClass(RedisTemplate)} + {@code @ConditionalOnProperty(redis)}
 * 双重门控。caffeine/none 模式下整个 {@code @Configuration} 不加载 -> 不触发 Redis/Lettuce 类加载
 * （per-bean {@code @ConditionalOnClass} 挂在总装配 @Configuration 上阻不住外层反射内省 @Bean 方法签名时的
 * 类型加载失败，须类级，§4.2 连带坑）。admin 经 {@code spring-boot-starter-data-redis}（非 optional）使 RedisTemplate
 * 始终在 classpath；{@code spring.cache.type=redis} 时本配置激活。
 *
 * <p>装配四件（均 redis 模式专属，caffeine 模式缺席由各自 ObjectProvider/默认 bean 兜底）：
 * <ul>
 *   <li>{@code RedisTemplate<String, TokenResult>} + Jackson 3 序列化（{@code @type} 保子类型，禁 @class，§4.2）。</li>
 *   <li>{@code CompositeTokenCache}（{@code @Bean("authTokenCache")}）L1+L2 复合 auth:token 缓存。</li>
 *   <li>{@link RedisTokenReverseIndex} 踢人反向索引 SET。</li>
 *   <li>{@link RedisLoginFailCounter} 原子 INCR 失败计数。</li>
 * </ul>
 * （分布式限流 LettuceBasedProxyManager+RedisBucketRateLimiter 归 {@code CherryRateLimitRedisConfiguration}。）
 */
@AutoConfiguration
@ConditionalOnClass(RedisTemplate.class)
@ConditionalOnProperty(name = "spring.cache.type", havingValue = "redis")
public class CherryRedisConfiguration {

    /**
     * auth:token L2 序列化 RedisTemplate（§4.2）。Jackson 3（{@code tools.jackson}）+ mixin 保 TokenResult 子类型；
     * key/value 均自定义序列化器（key=String、value=Jackson 3 JSON）。{@code @JsonTypeInfo}@type 替代 @class default typing。
     */
    @Bean
    public RedisTemplate<String, TokenResult> tokenResultRedisTemplate(RedisConnectionFactory connectionFactory) {
        ObjectMapper mapper = JsonMapper.builder()
                .findAndAddModules()
                .addMixIn(TokenResult.class, TokenResultJacksonMixin.class)
                .build();
        JacksonJsonRedisSerializer<TokenResult> valueSerializer =
                new JacksonJsonRedisSerializer<>(mapper, TokenResult.class);
        StringRedisSerializer keySerializer = new StringRedisSerializer();

        RedisTemplate<String, TokenResult> t = new RedisTemplate<>();
        t.setConnectionFactory(connectionFactory);
        t.setKeySerializer(keySerializer);
        t.setHashKeySerializer(keySerializer);
        t.setValueSerializer(valueSerializer);
        t.setHashValueSerializer(valueSerializer);
        t.afterPropertiesSet();
        return t;
    }

    /** auth:token 复合缓存（framework-cache 的 CherryRedisCacheManager 经 @Qualifier("authTokenCache") 运行期查找返回）。 */
    @Bean("authTokenCache")
    public Cache authTokenCache(RedisTemplate<String, TokenResult> tokenResultRedisTemplate) {
        return new CompositeTokenCache(tokenResultRedisTemplate);
    }

    /** 踢人反向索引（TokenService 经 ObjectProvider 可选注入）。 */
    @Bean
    public TokenReverseIndex redisTokenReverseIndex(StringRedisTemplate redis) {
        return new RedisTokenReverseIndex(redis);
    }

    /** redis 模式登录失败计数（CherrySecurityLoginConfiguration 仅注册 caffeine/none，此处补 redis）。 */
    @Bean
    public LoginFailCounter redisLoginFailCounter(StringRedisTemplate redis) {
        return new RedisLoginFailCounter(redis);
    }
}
