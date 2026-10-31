package com.pairup.reference;

import com.pairup.reference.ApiModels.AuthResponse;
import com.pairup.reference.ApiModels.CallInfo;
import com.pairup.reference.ApiModels.SessionSummary;
import com.pairup.reference.ApiModels.Topic;
import com.pairup.reference.ApiModels.UpdateMatchPreferencesRequest;
import com.pairup.reference.ApiModels.ChangePasswordRequest;
import com.pairup.reference.ApiModels.Conversation;
import com.pairup.reference.ApiModels.DevPracticeRequest;
import com.pairup.reference.ApiModels.DevPracticeResponse;
import com.pairup.reference.ApiModels.GoalToday;
import com.pairup.reference.ApiModels.EmailRequest;
import com.pairup.reference.ApiModels.LoginRequest;
import com.pairup.reference.ApiModels.MarkReadRequest;
import com.pairup.reference.ApiModels.MatchPreferences;
import com.pairup.reference.ApiModels.MediaStatusRequest;
import com.pairup.reference.ApiModels.RatingRequest;
import com.pairup.reference.ApiModels.ReportRequest;
import com.pairup.reference.ApiModels.ReportResponse;
import com.pairup.reference.ApiModels.MatchState;
import com.pairup.reference.ApiModels.MarkReadResponse;
import com.pairup.reference.ApiModels.MessagePage;
import com.pairup.reference.ApiModels.NotificationPage;
import com.pairup.reference.ApiModels.RefreshRequest;
import com.pairup.reference.ApiModels.RegisterTokenRequest;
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

    /** Đăng xuất mọi thiết bị KHÁC, giữ máy đang cầm (nút "Đăng xuất khỏi tất cả các thiết bị" trong màn Thiết bị đăng nhập). Một yêu cầu duy nhất. */
    @POST("api/auth/logout-all?keepCurrent=true")
    Call<Void> logoutOthers();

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

    // ------------------------------------------------------------------ gọi video cho bạn bè (sự kiện qua WebSocket /user/queue/call và thông báo đẩy FCM)

    /**
     * Bấm gọi. 201: RINGING (đang đổ chuông) hoặc BUSY (người kia đang bận, không đổ chuông); 200: trả lại cuộc đang mời, hoặc ACCEPTED nếu người kia vừa gọi bạn
     * cùng lúc (có agora). Lỗi: 403 NOT_FRIENDS / BLOCKED, 409 ALREADY_IN_CALL, 503 CALL_NOT_CONFIGURED.
     */
    @POST("api/conversations/{id}/call")
    Call<CallInfo> startCall(@Path("id") long conversationId);

    /** Người được gọi nhận: kết quả có agora để vào phòng. 409 CALL_EXPIRED / CALL_NOT_RINGING khi đã muộn (chỉ cần tắt popup). */
    @POST("api/calls/{id}/accept")
    Call<CallInfo> acceptCall(@Path("id") String callId);

    @POST("api/calls/{id}/reject")
    Call<CallInfo> rejectCall(@Path("id") String callId);

    /** Người gọi hủy lời mời (CANCELLED), hoặc một trong hai tắt máy khi đang gọi (ENDED, tự cộng phút vào mục tiêu của cả hai). Gọi lặp lại vô hại. */
    @POST("api/calls/{id}/end")
    Call<CallInfo> endCall(@Path("id") String callId);

    /** Hỏi lại trạng thái (mở từ thông báo đẩy, mất WebSocket) và xin token MỚI khi sắp hết hạn (agora.expiresAt). */
    @GET("api/calls/{id}")
    Call<CallInfo> callInfo(@Path("id") String callId);

    /** Đăng ký mã FCM của máy này: sau mỗi lần đăng nhập, mỗi lần mở app và trong onNewToken. Không đăng ký thì không nhận cuộc gọi khi app tắt. */
    @POST("api/notifications/register-token")
    Call<Void> registerPushToken(@Body RegisterTokenRequest request);

    /** Gọi TRƯỚC khi đăng xuất để tài khoản cũ không còn nhận cuộc gọi trên máy này. */
    @POST("api/notifications/unregister-token")
    Call<Void> unregisterPushToken(@Body RegisterTokenRequest request);

    // ------------------------------------------------------------------ luyện với người (ghép cặp; sự kiện qua WebSocket /user/queue/match và /user/queue/session)

    /**
     * Bấm tìm bạn luyện (phải đang nối WebSocket). Kết quả MATCHED (vào phòng ngay bằng session.agora) hoặc WAITING (chờ sự kiện MATCH_FOUND).
     * Bấm lặp lại vô hại. Lỗi: 409 ALREADY_IN_CALL (đang trong cuộc gọi bạn bè), 503 CALL_NOT_CONFIGURED.
     */
    @POST("api/match/join")
    Call<MatchState> matchJoin();

    /** Hủy tìm. Thường trả IDLE; trả MATCHED nếu đúng lúc đó đã được ghép (phải vào phòng, đừng bỏ qua). */
    @POST("api/match/leave")
    Call<MatchState> matchLeave();

    /** Hỏi lại trạng thái khi mở app / nối lại mạng, và xin token MỚI khi sắp hết hạn (session.agora.expiresAt). */
    @GET("api/match/current")
    Call<MatchState> matchCurrent();

    /** Next: kết thúc buổi (lý do NEXT) rồi vào hàng đợi lại. Kết quả WAITING hoặc MATCHED. 404 SESSION_NOT_FOUND nếu không thuộc buổi. */
    @POST("api/match/sessions/{id}/next")
    Call<MatchState> matchNext(@Path("id") String sessionId);

    /** Kết thúc buổi (lý do END). Gọi lặp lại vô hại, trả kết quả cuối. conversationId dùng cho Lưu bạn luyện (friendRequest), nhắn tin, chặn. */
    @POST("api/match/sessions/{id}/end")
    Call<SessionSummary> matchEnd(@Path("id") String sessionId);

    /** Báo mic/camera của mình (204). Người kia nhận PEER_MEDIA. 409 SESSION_ENDED nếu buổi đã kết thúc. */
    @PUT("api/match/sessions/{id}/status")
    Call<Void> matchMediaStatus(@Path("id") String sessionId, @Body MediaStatusRequest body);

    /** 👍 (1) / 👎 (-1) sau khi buổi kết thúc (204). 409 SESSION_NOT_ENDED nếu buổi còn đang diễn ra; đánh giá lại thì ghi đè. */
    @POST("api/match/sessions/{id}/rating")
    Call<Void> matchRate(@Path("id") String sessionId, @Body RatingRequest body);

    /** Báo cáo người kia (201 PENDING). 409 ALREADY_REPORTED nếu đã báo cáo, 429 nếu quá 10 báo cáo mỗi giờ. Không tự chặn: muốn chặn thì gọi API chặn riêng. */
    @POST("api/reports")
    Call<ReportResponse> report(@Body ReportRequest body);

    @GET("api/match/preferences")
    Call<MatchPreferences> matchPreferences();

    /** Sửa từng phần. 400 VALIDATION_ERROR: tắt hết cờ trình độ, chủ đề lạ, quá 5 chủ đề. */
    @PUT("api/match/preferences")
    Call<MatchPreferences> updateMatchPreferences(@Body UpdateMatchPreferencesRequest body);

    @GET("api/topics")
    Call<List<Topic>> topics();

    // ------------------------------------------------------------------ thông báo

    /** before: id của dòng cuối trang trước (null = từ mới nhất); limit 1 đến 100 (null = 30); unreadOnly cho bộ lọc "Chưa đọc". */
    @GET("api/notifications")
    Call<NotificationPage> notifications(@Query("unreadOnly") boolean unreadOnly, @Query("before") Long before, @Query("limit") Integer limit);

    @PUT("api/notifications/{id}/read")
    Call<Void> markNotificationRead(@Path("id") long id);

    @PUT("api/notifications/read-all")
    Call<Void> markAllNotificationsRead();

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
