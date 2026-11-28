package io.github.lecret4.zreader.translation.service;

/**
 * API 可用性测试结果模型
 */
public class TestResult {
    private final boolean success;
    private final long latencyMs;
    private final String message;

    public TestResult(boolean success, long latencyMs, String message) {
        this.success = success;
        this.latencyMs = latencyMs;
        this.message = message;
    }

    public boolean isSuccess() {
        return success;
    }

    public long getLatencyMs() {
        return latencyMs;
    }

    public String getMessage() {
        return message;
    }

    @Override
    public String toString() {
        return "TestResult{" +
                "success=" + success +
                ", latencyMs=" + latencyMs +
                ", message='" + message + '\'' +
                '}';
    }
}
