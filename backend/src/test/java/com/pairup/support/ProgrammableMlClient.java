package com.pairup.support;

import com.pairup.report.triage.MlClient;
import com.pairup.report.triage.MlException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * ml-service GIẢ cho test, điều khiển được: ghi lại các lô văn bản được gửi, cho lỗi theo ý (vài lần đầu, hoặc lỗi mãi), và chấm theo luật đơn giản:
 * văn bản chứa "idiot" là TOXIC tiếng Anh (0,97), chứa "ngu" là TOXIC tiếng Việt (0,88), còn lại OK (0,02). Thay thế bản HttpMlClient thật trong ngữ cảnh
 * test (@Primary, xem IntegrationTest.MailTestConfig). Gọi {@link #reset()} trước mỗi test.
 */
public class ProgrammableMlClient implements MlClient {

    private final AtomicInteger calls = new AtomicInteger();
    private final List<List<String>> batches = new CopyOnWriteArrayList<>();
    private volatile int failuresLeft;
    private volatile boolean alwaysFail;
    private volatile String modelVersion = "test-v1";

    public void reset() {
        calls.set(0);
        batches.clear();
        failuresLeft = 0;
        alwaysFail = false;
        modelVersion = "test-v1";
    }

    /** {@code n} lần gọi đầu bị lỗi (như ml-service chập chờn), sau đó chạy bình thường. */
    public void failFirst(int n) {
        failuresLeft = n;
    }

    /** Mọi lần gọi đều lỗi (như ml-service sập). */
    public void failAlways() {
        alwaysFail = true;
    }

    public int calls() {
        return calls.get();
    }

    /** Các lô văn bản đã nhận (kể cả lô bị cho lỗi). */
    public List<List<String>> batches() {
        return List.copyOf(batches);
    }

    @Override
    public Response classify(List<String> texts) {
        calls.incrementAndGet();
        batches.add(List.copyOf(texts));
        if (alwaysFail) {
            throw new MlException("ml-service giả: lỗi");
        }
        if (failuresLeft > 0) {
            failuresLeft--;
            throw new MlException("ml-service giả: lỗi tạm thời");
        }
        List<Result> results = new ArrayList<>();
        for (String t : texts) {
            String lower = t.toLowerCase();
            if (lower.contains("idiot")) {
                results.add(new Result("en", 0.97, "TOXIC"));
            } else if (lower.contains("ngu")) {
                results.add(new Result("vi", 0.88, "TOXIC"));
            } else {
                results.add(new Result("en", 0.02, "OK"));
            }
        }
        return new Response(modelVersion, results);
    }
}
