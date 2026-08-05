package com.cherry.framework.security.captcha;

import com.cherry.common.constant.CacheConstants;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 验证码服务（§6.3）。手写 {@link BufferedImage}（零依赖、避旧 captcha 库 JDK25 兼容风险）：
 * 4 位字母数字 + Graphics2D 干扰线/噪点 -> Base64 PNG。
 *
 * <p>存 {@code auth:captcha} 缓存（key=captchaId、TTL=5min，§4.1）；{@link #validate} **校验即 evict**
 * （单次消费、成败均清，防同码暴力枚举，§4.1）。P3 真实登录复用本服务（cherry-system AuthController）。
 *
 * <p>headless：Boot 服务端默认 {@code java.awt.headless=true}，{@link Graphics2D} 渲染在 headless 模式可用。
 */
@Component
public class CaptchaService {

    /** 排除易混字符（O/0/I/1 等）的字母数字表 */
    private static final char[] CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();

    private static final int WIDTH = 130;
    private static final int HEIGHT = 44;
    private static final int CODE_LENGTH = 4;
    private static final int NOISE_LINES = 5;
    private static final int NOISE_DOTS = 40;

    private final Cache captchaCache;

    public CaptchaService(CacheManager cacheManager) {
        this.captchaCache = cacheManager.getCache(CacheConstants.CAPTCHA);
    }

    /** 生成验证码 -> {@link CaptchaVo}（captchaId + Base64 PNG） */
    public CaptchaVo generate() {
        String captchaId = UUID.randomUUID().toString().replace("-", "");
        String code = randomCode();
        String image = drawImage(code);
        captchaCache.put(captchaId, code);
        return new CaptchaVo(captchaId, image);
    }

    /**
     * 校验验证码（**校验即消费**：无论成败均 evict，§4.1）。
     *
     * @param captchaId 会话级验证码 id（GET /auth/captcha 下发）
     * @param input     用户输入
     * @return true=校验通过；false=不通过/不存在/已消费
     */
    public boolean validate(String captchaId, String input) {
        if (captchaId == null || input == null) {
            return false;
        }
        Cache.ValueWrapper wrapper = captchaCache.get(captchaId);
        captchaCache.evict(captchaId);   // 单次消费（成败均清，§4.1）
        return wrapper != null
                && wrapper.get() instanceof String code
                && code.equalsIgnoreCase(input.trim());
    }

    // ---------------- 绘制 ----------------

    private String randomCode() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            sb.append(CHARS[r.nextInt(CHARS.length)]);
        }
        return sb.toString();
    }

    private String drawImage(String code) {
        BufferedImage img = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            ThreadLocalRandom r = ThreadLocalRandom.current();
            // 背景
            g.setColor(new Color(248, 248, 248));
            g.fillRect(0, 0, WIDTH, HEIGHT);
            // 噪点
            for (int i = 0; i < NOISE_DOTS; i++) {
                g.setColor(new Color(r.nextInt(200), r.nextInt(200), r.nextInt(200)));
                g.fillRect(r.nextInt(WIDTH), r.nextInt(HEIGHT), 1, 1);
            }
            // 干扰线
            for (int i = 0; i < NOISE_LINES; i++) {
                g.setColor(new Color(r.nextInt(180), r.nextInt(180), r.nextInt(180)));
                g.drawLine(r.nextInt(WIDTH), r.nextInt(HEIGHT), r.nextInt(WIDTH), r.nextInt(HEIGHT));
            }
            // 字符（轻微旋转、随机色）
            g.setFont(new Font("Arial", Font.BOLD, 28));
            int x = 12;
            for (int i = 0; i < code.length(); i++) {
                g.setColor(new Color(20 + r.nextInt(110), 20 + r.nextInt(110), 20 + r.nextInt(110)));
                double theta = (r.nextDouble() - 0.5) * 0.5;   // ±~14°
                g.rotate(theta, x, 32);
                g.drawString(String.valueOf(code.charAt(i)), x, 32);
                g.rotate(-theta, x, 32);
                x += 28;
            }
            g.dispose();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(img, "png", bos);
            return Base64.getEncoder().encodeToString(bos.toByteArray());
        } catch (Exception e) {
            throw new IllegalStateException("captcha 绘制失败", e);
        } finally {
            g.dispose();
        }
    }

    /** 验证码 VO（captchaId + Base64 PNG） */
    public record CaptchaVo(String captchaId, String image) {}
}
