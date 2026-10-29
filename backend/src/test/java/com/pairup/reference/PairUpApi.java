package com.pairup.reference;

import com.pairup.reference.ApiModels.AuthResponse;
import com.pairup.reference.ApiModels.ChangePasswordRequest;
import com.pairup.reference.ApiModels.Conversation;
import com.pairup.reference.ApiModels.DevPracticeRequest;
import com.pairup.reference.ApiModels.DevPracticeResponse;
import com.pairup.reference.ApiModels.GoalToday;
import com.pairup.reference.ApiModels.EmailRequest;
import com.pairup.reference.ApiModels.LoginRequest;
import com.pairup.reference.ApiModels.MarkReadRequest;
import com.pairup.reference.ApiModels.MarkReadResponse;
import com.pairup.reference.ApiModels.MessagePage;
import com.pairup.reference.ApiModels.OpenConversationRequest;
import com.pairup.reference.ApiModels.RefreshRequest;
import com.pairup.reference.ApiModels.RegisterRequest;
import com.pairup.reference.ApiModels.RegisterResponse;
import com.pairup.reference.ApiModels.ResetPasswordRequest;
import com.pairup.reference.ApiModels.ResetTokenResponse;
import com.pairup.reference.ApiModels.Session;
import com.pairup.reference.ApiModels.Settings;
import com.pairup.reference.ApiModels.UpdateProfileRequest;
import com.pairup.reference.ApiModels.UpdateSettingsRequest;
import com.pairup.reference.ApiModels.User;
import com.pairup.reference.ApiModels.VerifyEmailRequest;
import com.pairup.reference.ApiModels.VerifyResetCodeRequest;
import java.util.List;
import okhttp3.MultipartBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Multipart;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Part;
import retrofit2.http.Path;
import retrofit2.http.Query;

/**
 * GIAO DIỆN RETROFIT MẪU cho các API ĐÃ LÀM của backend (copy vào dự án Android). Có test chạy với server thật:
 * backend/src/test/java/com/pairup/reference/ReferenceApiTest.java.
 *
 * Địa chỉ gốc (baseUrl) phải kết thúc bằng "/": máy ảo Android "http://10.0.2.2:8080/", chạy thật "https://api.ten-mien.com/".
 * Các API công khai (đăng ký, đăng nhập, quên mật khẩu...) không cần token; các API còn lại cần header Authorization, đã được
 * AuthInterceptor gắn tự động (xem PairUpAuth). Kết quả 204 (không nội dung) dùng Call&lt;Void&gt;.
 * Lỗi (mã 4xx/5xx) KHÔNG làm Retrofit ném ngoại lệ: kiểm tra response.isSuccessful() rồi đọc lỗi bằng ApiErrors.parse(response).
 */
public interface PairUpApi {

    // ------------------------------------------------------------------ đăng ký, đăng nhập (công khai)

    @POST("api/auth/register")
    Call<RegisterResponse> register(@Body RegisterRequest body);

    @POST("api/auth/verify-email")
    Call<AuthResponse> verifyEmail(@Body VerifyEmailRequest body);

    @POST("api/auth/resend-verification")
    Call<Void> resendVerification(@Body EmailRequest body);

    @POST("api/auth/login")
    Call<AuthResponse> login(@Body LoginRequest body);

    @POST("api/auth/refresh")
    Call<AuthResponse> refresh(@Body RefreshRequest body);

    @POST("api/auth/forgot-password")
    Call<Void> forgotPassword(@Body EmailRequest body);

    @POST("api/auth/verify-reset-code")
    Call<ResetTokenResponse> verifyResetCode(@Body VerifyResetCodeRequest body);

    @POST("api/auth/reset-password")
    Call<Void> resetPassword(@Body ResetPasswordRequest body);

    // ------------------------------------------------------------------ cần đăng nhập

    @POST("api/auth/logout")
    Call<Void> logout();

    @POST("api/auth/logout-all")
    Call<Void> logoutAll();

    @GET("api/users/me")
    Call<User> me();

    @PUT("api/users/me")
    Call<User> updateProfile(@Body UpdateProfileRequest body);

    @PUT("api/users/me/password")
    Call<AuthResponse> changePassword(@Body ChangePasswordRequest body);

    @GET("api/users/me/sessions")
    Call<List<Session>> sessions();

    @DELETE("api/users/me/sessions/{familyId}")
    Call<Void> revokeSession(@Path("familyId") String familyId);

    @GET("api/users/me/settings")
    Call<Settings> settings();

    @PUT("api/users/me/settings")
    Call<Settings> updateSettings(@Body UpdateSettingsRequest body);

    /** Phần tên PHẢI là "file". Nén ảnh bằng Bitmap.compress(JPEG, 85) trước khi gửi (xem docs/android-guide.md). */
    @Multipart
    @POST("api/users/me/avatar")
    Call<User> uploadAvatar(@Part MultipartBody.Part file);

    @DELETE("api/users/me/avatar")
    Call<Void> deleteAvatar();

    // ------------------------------------------------------------------ kết bạn (trong màn chat; sự kiện báo cho người kia qua WebSocket /user/queue/friend)

    /** Nút "Kết bạn". Trả tóm tắt cuộc trò chuyện với friendStatus mới (REQUEST_SENT, hoặc FRIENDS nếu người kia đã mời mình trước). */
    @POST("api/conversations/{id}/friend-request")
    Call<Conversation> friendRequest(@Path("id") long conversationId);

    @POST("api/conversations/{id}/friend-request/accept")
    Call<Conversation> acceptFriend(@Path("id") long conversationId);

    @POST("api/conversations/{id}/friend-request/decline")
    Call<Conversation> declineFriend(@Path("id") long conversationId);

    /** Hủy bạn: cuộc trò chuyện và tin nhắn vẫn còn. */
    @DELETE("api/conversations/{id}/friend")
    Call<Conversation> unfriend(@Path("id") long conversationId);

    // ------------------------------------------------------------------ mục tiêu hôm nay

    /** Gọi khi mở màn và mỗi lần quay lại màn (buổi luyện chỉ được tính khi đã kết thúc). Đổi mục tiêu: updateProfile với dailyGoalMinutes. */
    @GET("api/goals/today")
    Call<GoalToday> goalToday();

    /** API TẠM (cần PRACTICE_DEV=true ở backend): khai báo vừa luyện xong một buổi để dựng giao diện. */
    @POST("api/dev/practice")
    Call<DevPracticeResponse> devPractice(@Body DevPracticeRequest body);

    /** API TẠM: xóa sạch dữ liệu luyện tập và chuỗi của mình. */
    @DELETE("api/dev/practice")
    Call<Void> devPracticeReset();

    // ------------------------------------------------------------------ tin nhắn (gửi và nhận tin qua WebSocket, xem PairUpStompClient)

    /** API TẠM cho giai đoạn phát triển (cần CHAT_DEV_CREATE=true ở backend). */
    @POST("api/conversations")
    Call<Conversation> openConversation(@Body OpenConversationRequest body);

    @GET("api/conversations")
    Call<List<Conversation>> conversations();

    /** Không tham số: trang mới nhất (mới nhất trước). before: cuộn lên. after: lấy bù tin đã lỡ (cũ nhất trước). */
    @GET("api/conversations/{id}/messages")
    Call<MessagePage> messages(@Path("id") long conversationId,
                               @Query("before") Long before,
                               @Query("after") Long after,
                               @Query("limit") Integer limit);

    @POST("api/conversations/{id}/read")
    Call<MarkReadResponse> markRead(@Path("id") long conversationId, @Body MarkReadRequest body);

    @POST("api/conversations/{id}/block")
    Call<Void> block(@Path("id") long conversationId);

    @POST("api/conversations/{id}/unblock")
    Call<Void> unblock(@Path("id") long conversationId);
}
