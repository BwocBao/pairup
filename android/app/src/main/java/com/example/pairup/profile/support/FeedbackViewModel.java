package com.example.pairup.profile.support;

import android.app.Application;
import android.content.ContentResolver;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.pairup.core.Event;
import com.example.pairup.core.ImageCompressor;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.FeedbackRepository;
import com.example.pairup.network.ApiModels.FeedbackRequest;
import com.example.pairup.network.ApiModels.FeedbackResponse;
import com.example.pairup.network.ApiModels.ScreenshotResponse;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Gửi góp ý / báo lỗi. Hai bước: (1) gửi nội dung, (2) nếu có ảnh chụp màn hình thì nén ảnh ở luồng nền rồi đính kèm vào góp ý vừa tạo.
 *
 * <p>Góp ý đã gửi thì KHÔNG mất dù bước ảnh thất bại: khi đó kết quả là {@link Outcome#SENT_WITHOUT_IMAGE} kèm lý do, để màn hình báo
 * "đã gửi nhưng chưa đính kèm được ảnh" thay vì bắt người dùng gõ lại. Chỉ khi bước (1) thất bại mới báo lỗi và giữ nguyên biểu mẫu.
 * Đang gửi thì bỏ qua lần bấm nữa (chống gửi trùng).</p>
 */
public class FeedbackViewModel extends AndroidViewModel {

    /** Kết quả cuối của một lần gửi thành công. */
    public enum Outcome { SENT, SENT_WITHOUT_IMAGE }

    /** Kết quả kèm lý do khi mất ảnh (null nếu {@link Outcome#SENT}). */
    public static final class Result {
        public final Outcome outcome;
        @Nullable
        public final String imageProblem;

        Result(Outcome outcome, @Nullable String imageProblem) {
            this.outcome = outcome;
            this.imageProblem = imageProblem;
        }
    }

    private final FeedbackRepository repository = new FeedbackRepository();
    private final ExecutorService imageWorker = Executors.newSingleThreadExecutor();

    private final MutableLiveData<Boolean> sending = new MutableLiveData<>(false);
    private final MutableLiveData<Event<Result>> done = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> error = new MutableLiveData<>();

    public FeedbackViewModel(@NonNull Application application) {
        super(application);
    }

    /** true trong lúc đang gửi: màn hình tắt nút Gửi để khỏi bấm hai lần. */
    public LiveData<Boolean> getSending() {
        return sending;
    }

    /** Gửi xong (có thể thiếu ảnh). Màn hình hiện hộp thoại cảm ơn rồi quay lại. */
    public LiveData<Event<Result>> getDone() {
        return done;
    }

    /** Gửi nội dung thất bại (mạng, quá giới hạn 5 lần mỗi giờ...): câu tiếng Việt để hiện cho người dùng. Biểu mẫu giữ nguyên. */
    public LiveData<Event<String>> getError() {
        return error;
    }

    /**
     * Gửi {@code request}; {@code screenshot} (có thể null) là ảnh người dùng đã chọn, đọc bằng {@code resolver}. Phải gọi ở main thread.
     */
    public void submit(@NonNull ContentResolver resolver, @NonNull FeedbackRequest request, @Nullable Uri screenshot) {
        if (Boolean.TRUE.equals(sending.getValue())) {
            return;
        }
        sending.setValue(true);
        repository.send(request, new AuthRepository.Callback<FeedbackResponse>() {
            @Override
            public void onSuccess(FeedbackResponse data) {
                if (screenshot == null) {
                    finish(Outcome.SENT, null);
                } else {
                    attach(resolver, data.id, screenshot);
                }
            }

            @Override
            public void onError(String message) {
                sending.setValue(false);
                error.setValue(new Event<>(message));
            }
        });
    }

    private void attach(ContentResolver resolver, long feedbackId, Uri screenshot) {
        imageWorker.execute(() -> {
            byte[] jpeg;
            try {
                jpeg = ImageCompressor.toAvatarJpeg(resolver, screenshot);   // cùng cách nén với ảnh đại diện: JPEG, cạnh dài tối đa 1600, nhẹ hơn 2 MB
            } catch (IOException e) {
                finishFromWorker(Outcome.SENT_WITHOUT_IMAGE, e.getMessage());
                return;
            }
            repository.attachScreenshot(feedbackId, jpeg, new AuthRepository.Callback<ScreenshotResponse>() {
                @Override
                public void onSuccess(ScreenshotResponse data) {
                    finish(Outcome.SENT, null);
                }

                @Override
                public void onError(String message) {
                    finish(Outcome.SENT_WITHOUT_IMAGE, message);
                }
            });
        });
    }

    /** Chạy ở main thread. */
    private void finish(Outcome outcome, @Nullable String imageProblem) {
        sending.setValue(false);
        done.setValue(new Event<>(new Result(outcome, imageProblem)));
    }

    /** Chạy ở luồng nền (sau khi nén ảnh lỗi). */
    private void finishFromWorker(Outcome outcome, @Nullable String imageProblem) {
        sending.postValue(false);
        done.postValue(new Event<>(new Result(outcome, imageProblem)));
    }

    @Override
    protected void onCleared() {
        imageWorker.shutdownNow();
        super.onCleared();
    }
}
