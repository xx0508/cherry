package com.cherry.framework.openapi.web;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * 缓存请求体的请求包装器（P5 -> framework-openapi，§6.4）。
 *
 * <p>{@code AppAuthFilter} 须读请求体算 bodyHash（SHA-256 纳入签名串），但 ServletInputStream 只能读一次--
 * 直接消费则下游 controller 拿不到 body。本包装器在构造时一次性读全 body 入 {@code byte[]}，
 * {@link #getInputStream()}/{@link #getReader()} 每次返基于缓存的新流，供 filter 与 controller 各自重复读取。
 *
 * <p>无 body（GET 等）缓存为空数组。仅 {@code /openapi/**} 链使用，不影响内网链。
 */
public final class CachedBodyHttpServletRequest extends HttpServletRequestWrapper {

    private final byte[] cachedBody;

    /**
     * 工厂：先读全 body（可能抛 IOException）再构造对象--I/O 在对象构造之前完成，
     * 构造器本身不抛，免 CT_CONSTRUCTOR_THROW 终结器攻击（SpotBugs）。无 body（GET）-> 空数组。
     */
    public static CachedBodyHttpServletRequest wrap(HttpServletRequest request) throws IOException {
        try (ServletInputStream is = request.getInputStream()) {
            return new CachedBodyHttpServletRequest(request, is.readAllBytes());
        }
    }

    private CachedBodyHttpServletRequest(HttpServletRequest request, byte[] body) {
        super(request);
        this.cachedBody = body;
    }

    /** @return 缓存的 body 字节（无 body 为空数组，非 null） */
    public byte[] cachedBody() {
        return cachedBody;
    }

    @Override
    public ServletInputStream getInputStream() {
        return new CachedServletInputStream(cachedBody);
    }

    @Override
    public BufferedReader getReader() {
        return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
    }

    /** 基于内存 byte[] 的 ServletInputStream（{@code readAllBytes} 后无需网络/再次消费） */
    private static final class CachedServletInputStream extends ServletInputStream {
        private final ByteArrayInputStream delegate;

        CachedServletInputStream(byte[] body) {
            this.delegate = new ByteArrayInputStream(body);
        }

        @Override
        public boolean isFinished() {
            return delegate.available() == 0;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener readListener) {
            throw new UnsupportedOperationException("Cached body stream 不支持异步读");
        }

        @Override
        public int read() {
            return delegate.read();
        }

        @Override
        public int read(byte[] b, int off, int len) {
            return delegate.read(b, off, len);
        }
    }
}
