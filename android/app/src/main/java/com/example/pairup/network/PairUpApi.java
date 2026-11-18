package com.example.pairup.network;

import com.example.pairup.network.ApiModels.AiFeedback;
import com.example.pairup.network.ApiModels.AiMemory;
import com.example.pairup.network.ApiModels.AiScenario;
import com.example.pairup.network.ApiModels.AiSession;
import com.example.pairup.network.ApiModels.AiSessionDetail;
import com.example.pairup.network.ApiModels.AiSessionPage;
import com.example.pairup.network.ApiModels.AuthResponse;
import com.example.pairup.network.ApiModels.ChangePasswordRequest;
import com.example.pairup.network.ApiModels.CallInfo;
import com.example.pairup.network.ApiModels.Conversation;
import com.example.pairup.network.ApiModels.NotificationPage;
import com.example.pairup.network.ApiModels.GoalToday;
import com.example.pairup.network.ApiModels.EmailRequest;
import com.example.pairup.network.ApiModels.FcmTokenRequest;
import com.example.pairup.network.ApiModels.LevelHistory;
import com.example.pairup.network.ApiModels.MatchHistoryPage;
import com.example.pairup.network.ApiModels.ProgressResponse;
import com.example.pairup.network.ApiModels.FeedbackRequest;
import com.example.pairup.network.ApiModels.FeedbackResponse;
import com.example.pairup.network.ApiModels.ScreenshotResponse;
import com.example.pairup.network.ApiModels.LoginRequest;
import com.example.pairup.network.ApiModels.MarkReadRequest;
import com.example.pairup.network.ApiModels.MarkReadResponse;
import com.example.pairup.network.ApiModels.MessagePage;
import com.example.pairup.network.ApiModels.RefreshRequest;
import com.example.pairup.network.ApiModels.ResumeAiSessionRequest;
import com.example.pairup.network.ApiModels.StartAiSessionRequest;
import com.example.pairup.network.ApiModels.StartedAiSession;
import com.example.pairup.network.ApiModels.RegisterRequest;
import com.example.pairup.network.ApiModels.RegisterResponse;
import com.example.pairup.network.ApiModels.ResetPasswordRequest;
import com.example.pairup.network.ApiModels.ResetTokenResponse;
import com.example.pairup.network.ApiModels.Session;
import com.example.pairup.network.ApiModels.Settings;
import com.example.pairup.network.ApiModels.UpdateProfileRequest;
import com.example.pairup.network.ApiModels.UpdateSettingsRequest;
import com.example.pairup.network.ApiModels.User;
import com.example.pairup.network.ApiModels.VerifyEmailRequest;
import com.example.pairup.network.ApiModels.VerifyResetCodeRequest;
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
 * GIAO DIỆN RETROFIT cho các API của backend PairUp.
 *
 * Địa chỉ gốc (baseUrl) phải kết thúc bằng "/": máy ảo Android "http://10.0.2.2:8080/", chạy thật "https://api.ten-mien.com/".
 * Các API công khai (đăng ký, đăng nhập, quên mật khẩu...) không cần token; các API còn lại cần header Authorization, đã được
 * AuthInterceptor gắn tự động (xem PairUpAuth). Kết quả 204 (không nội dung) dùng Call&lt;Void&gt;.
 * Lỗi (mã 4xx/5xx) KHÔNG làm Retrofit ném ngoại lệ: kiểm tra response.isSuccessful() rồi đọc lỗi bằng PairUpAuth.parseError(response).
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

    /** Mục tiêu hôm nay, kèm chuỗi ngày (màn Hồ sơ lấy chuỗi từ đây). */
    @GET("api/goals/today")
    Call<GoalToday> goalToday();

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

    /**
     * Gửi tin ảnh (phần multipart tên "file", JPEG hoặc PNG tối đa 2 MB; nén bằng ImageCompressor). {@code clientMsgId} chống trùng như tin chữ: gửi lại khi lỗi
     * mạng với ĐÚNG mã cũ thì server trả lại tin đã có. Trả tin vừa tạo (type = IMAGE, imageUrl). Lỗi: 400 INVALID_IMAGE, 403 BLOCKED, 413, 429 (10 ảnh mỗi 10 phút),
     * 502 IMAGE_UPLOAD_FAILED, 503 STORAGE_UNAVAILABLE.
     */
    @Multipart
    @POST("api/conversations/{id}/images")
    Call<ApiModels.Message> sendChatImage(@Path("id") long conversationId,
                                          @Query("clientMsgId") String clientMsgId,
                                          @Part MultipartBody.Part file);

    /** Sửa tin chữ của mình (trong 15 phút, chưa thu hồi). Trả tin sau khi sửa. Lỗi: 403 NOT_SENDER, 409 NOT_EDITABLE, 409 EDIT_WINDOW_PASSED, 409 MESSAGE_DELETED. */
    @PUT("api/conversations/{id}/messages/{messageId}")
    Call<ApiModels.Message> editMessage(@Path("id") long conversationId,
                                        @Path("messageId") long messageId,
                                        @Body ApiModels.EditMessageRequest body);

    /** Thu hồi tin của mình (chữ hoặc ảnh, bất kỳ lúc nào). Trả tin ở dạng đã thu hồi; bấm lặp lại vô hại. Lỗi: 403 NOT_SENDER, 502 MESSAGE_DELETE_FAILED. */
    @DELETE("api/conversations/{id}/messages/{messageId}")
    Call<ApiModels.Message> deleteMessage(@Path("id") long conversationId, @Path("messageId") long messageId);

    @POST("api/conversations/{id}/block")
    Call<Void> block(@Path("id") long conversationId);

    @POST("api/conversations/{id}/unblock")
    Call<Void> unblock(@Path("id") long conversationId);

    /** Báo cáo người trong cuộc trò chuyện (201). 409 ALREADY_REPORTED nếu đã báo; tối đa 10 lần mỗi giờ. */
    @POST("api/reports")
    Call<Void> report(@Body com.example.pairup.network.ApiModels.ReportRequest body);

    // ------------------------------------------------------------------ kết bạn (lời mời trong màn Thông báo)

    /** Gửi lời mời kết bạn (nút Kết bạn trong màn chat). Người kia đã mời mình trước thì thành bạn ngay. 403 BLOCKED nếu đang chặn nhau. */
    @POST("api/conversations/{id}/friend-request")
    Call<Conversation> sendFriendRequest(@Path("id") long conversationId);

    /** Chấp nhận lời mời của người kia: hai người thành bạn. 409 NO_PENDING_REQUEST nếu lời mời không còn. */
    @POST("api/conversations/{id}/friend-request/accept")
    Call<Conversation> acceptFriend(@Path("id") long conversationId);

    /** Từ chối lời mời của người kia. */
    @POST("api/conversations/{id}/friend-request/decline")
    Call<Conversation> declineFriend(@Path("id") long conversationId);

    /** Hủy bạn: về NONE (hai người vẫn còn cuộc trò chuyện, không báo gì cho người kia). */
    @DELETE("api/conversations/{id}/friend")
    Call<Conversation> unfriend(@Path("id") long conversationId);

    // ------------------------------------------------------------------ thông báo

    /** before: id của dòng cuối trang trước (null = từ mới nhất); limit 1 đến 100 (null = 30); unreadOnly cho bộ lọc "Chưa đọc". */
    @GET("api/notifications")
    Call<NotificationPage> notifications(@Query("unreadOnly") boolean unreadOnly, @Query("before") Long before, @Query("limit") Integer limit);

    @PUT("api/notifications/{id}/read")
    Call<Void> markNotificationRead(@Path("id") long id);

    @PUT("api/notifications/read-all")
    Call<Void> markAllNotificationsRead();

    // ------------------------------------------------------------------ thông báo đẩy (FCM)

    /** Gắn mã thiết bị FCM với tài khoản đang đăng nhập (gọi sau mỗi lần đăng nhập, mở app, và khi Firebase đổi mã). */
    @POST("api/notifications/register-token")
    Call<Void> registerFcmToken(@Body FcmTokenRequest body);

    /** Gỡ mã thiết bị khỏi tài khoản: gọi TRƯỚC khi đăng xuất, để tài khoản cũ không còn nhận cuộc gọi trên máy này. */
    @POST("api/notifications/unregister-token")
    Call<Void> unregisterFcmToken(@Body FcmTokenRequest body);

    // ------------------------------------------------------------------ gọi video

    /** Bấm gọi: 201 RINGING (đổ chuông) hoặc BUSY (người kia bận); 200 RINGING (đã mời rồi) hoặc ACCEPTED (người kia vừa gọi mình, tự nhận). */
    @POST("api/conversations/{id}/call")
    Call<CallInfo> startCall(@Path("id") long conversationId);

    /** Người được gọi nhận: kết quả có {@code agora} để vào phòng. 409 CALL_EXPIRED hoặc CALL_NOT_RINGING nếu đã muộn. */
    @POST("api/calls/{callId}/accept")
    Call<CallInfo> acceptCall(@Path("callId") String callId);

    @POST("api/calls/{callId}/reject")
    Call<CallInfo> rejectCall(@Path("callId") String callId);

    /** Người gọi hủy lúc đang đổ chuông, hoặc một bên tắt máy lúc đang nói chuyện. */
    @POST("api/calls/{callId}/end")
    Call<CallInfo> endCall(@Path("callId") String callId);

    /** Trạng thái hiện tại của một cuộc gọi (kèm {@code agora} mới nếu đang ACCEPTED: dùng để gia hạn token). */
    @GET("api/calls/{callId}")
    Call<CallInfo> call(@Path("callId") String callId);

    /** Báo bật hoặc tắt mic, camera khi đang gọi (204). 409 CALL_NOT_ACCEPTED nếu cuộc gọi chưa được nhận hoặc đã kết thúc. Người kia nhận sự kiện PEER_MEDIA. */
    @PUT("api/calls/{callId}/status")
    Call<Void> callMediaStatus(@Path("callId") String callId, @Body com.example.pairup.network.ApiModels.MediaStatusRequest body);

    // ------------------------------------------------------------------ luyện với người (ghép cặp; sự kiện qua WebSocket /user/queue/match và /user/queue/session)

    /**
     * Bấm tìm bạn luyện (phải đang nối WebSocket). Kết quả MATCHED (vào phòng ngay bằng session.agora) hoặc WAITING (chờ sự kiện MATCH_FOUND). Bấm lặp lại vô hại.
     * Lỗi: 409 ALREADY_IN_CALL (đang trong cuộc gọi bạn bè), 503 CALL_NOT_CONFIGURED.
     */
    @POST("api/match/join")
    Call<ApiModels.MatchStateInfo> matchJoin();

    /** Hủy tìm. Thường trả IDLE; trả MATCHED nếu đúng lúc đó đã được ghép (phải vào phòng, đừng bỏ qua). */
    @POST("api/match/leave")
    Call<ApiModels.MatchStateInfo> matchLeave();

    /** Hỏi lại trạng thái (mở app, nối lại mạng) và xin token MỚI khi sắp hết hạn (session.agora.expiresAt). */
    @GET("api/match/current")
    Call<ApiModels.MatchStateInfo> matchCurrent();

    /** Next: kết thúc buổi (lý do NEXT) rồi vào hàng đợi lại. Kết quả WAITING hoặc MATCHED. */
    @POST("api/match/sessions/{id}/next")
    Call<ApiModels.MatchStateInfo> matchNext(@Path("id") String sessionId);

    /** Kết thúc buổi (lý do END). Gọi lặp lại vô hại, trả kết quả cuối. conversationId dùng cho Lưu bạn luyện, nhắn tin, chặn. */
    @POST("api/match/sessions/{id}/end")
    Call<ApiModels.SessionSummary> matchEnd(@Path("id") String sessionId);

    /** Báo mic/camera của mình (204). Người kia nhận PEER_MEDIA. 409 SESSION_ENDED nếu buổi đã kết thúc. */
    @PUT("api/match/sessions/{id}/status")
    Call<Void> matchMediaStatus(@Path("id") String sessionId, @Body ApiModels.MediaStatusRequest body);

    /** Thích (1) hoặc không thích (-1) sau khi buổi kết thúc (204). 409 SESSION_NOT_ENDED nếu buổi còn đang diễn ra; đánh giá lại thì ghi đè. */
    @POST("api/match/sessions/{id}/rating")
    Call<Void> matchRate(@Path("id") String sessionId, @Body ApiModels.RatingRequest body);

    @GET("api/match/preferences")
    Call<ApiModels.MatchPreferences> matchPreferences();

    /** Các chủ đề đang hiện, theo thứ tự hiển thị (admin quản lý nên gọi mỗi lần mở màn Luyện với người). */
    @GET("api/topics")
    Call<List<ApiModels.MatchTopic>> topics();

    /** Sửa từng phần. 400 VALIDATION_ERROR: tắt hết cờ trình độ, chủ đề lạ, quá 5 chủ đề. */
    @PUT("api/match/preferences")
    Call<ApiModels.MatchPreferences> updateMatchPreferences(@Body ApiModels.UpdateMatchPreferencesRequest body);

    /** Gửi góp ý hoặc báo lỗi (201). Tối đa 5 lần mỗi giờ; quá thì 429. */
    @POST("api/feedback")
    Call<FeedbackResponse> sendFeedback(@Body FeedbackRequest request);

    /** Đính kèm ảnh chụp màn hình (phần multipart tên "file", JPEG hoặc PNG tối đa 2 MB) vào góp ý vừa gửi; chỉ chủ góp ý làm được. Gửi lại là thay ảnh. */
    @Multipart
    @POST("api/feedback/{id}/screenshot")
    Call<ScreenshotResponse> attachFeedbackScreenshot(@Path("id") long id, @Part MultipartBody.Part file);

    /** Tiến bộ: chuỗi ngày, tổng thời gian nói, biểu đồ {@code days} ngày gần nhất (1 đến 90) và tiến độ lên trình độ. */
    @GET("api/progress")
    Call<ProgressResponse> progress(@Query("days") int days);

    /** Hành trình trình độ (A2, B1, B2 kèm ngày), cũ nhất ở đầu. */
    @GET("api/users/me/level-history")
    Call<LevelHistory> levelHistory();

    /** Lịch sử các buổi luyện với người, mới nhất trước. {@code before} = {@code startedAt} của buổi cuối trang trước (null cho trang đầu); {@code limit} 1 đến 50. */
    @GET("api/history/matches")
    Call<MatchHistoryPage> matchHistory(@Query("before") String before, @Query("limit") int limit);

    // ------------------------------------------------------------------ gia sư AI (hội thoại thời gian thực đi qua WebSocket, xem ChatRealtime)

    /** Chủ đề gợi ý theo mục tiêu và trình độ trong hồ sơ (ngang hoặc khó hơn trình độ), tối đa 10. */
    @GET("api/ai/scenarios/recommended")
    Call<List<AiScenario>> aiRecommendedScenarios();

    /** Tìm chủ đề theo từ khóa và mức khó (cả hai tùy chọn). */
    @GET("api/ai/scenarios")
    Call<List<AiScenario>> aiScenarios(@Query("query") String query, @Query("level") String level);

    /** Bắt đầu buổi luyện. 409 AI_SESSION_ACTIVE nếu đang có buổi chạy, 429 AI_QUOTA_EXCEEDED nếu hết buổi hôm nay. */
    @POST("api/ai/sessions")
    Call<StartedAiSession> aiStartSession(@Body StartAiSessionRequest body);

    /** Tiếp tục một buổi cũ: tạo buổi MỚI nối tiếp, gia sư nhớ ngữ cảnh. Body có thể rỗng (giữ cách sửa lỗi cũ). */
    @POST("api/ai/sessions/{id}/resume")
    Call<StartedAiSession> aiResumeSession(@Path("id") String id, @Body ResumeAiSessionRequest body);

    /** Kết thúc buổi (xếp việc chấm điểm). Gọi lặp lại an toàn. */
    @POST("api/ai/sessions/{id}/end")
    Call<AiSession> aiEndSession(@Path("id") String id);

    /** Nhận xét cuối buổi; status PENDING thì hỏi lại sau 1-2 giây. */
    @GET("api/ai/sessions/{id}/feedback")
    Call<AiFeedback> aiFeedback(@Path("id") String id);

    /** Lịch sử các buổi với gia sư AI, mới nhất trước. */
    @GET("api/ai/sessions")
    Call<AiSessionPage> aiSessions(@Query("before") String before, @Query("limit") int limit);

    /** Chi tiết một buổi (các lượt hội thoại và thẻ sửa lỗi). */
    @GET("api/ai/sessions/{id}")
    Call<AiSessionDetail> aiSessionDetail(@Path("id") String id);

    /** Xóa một buổi (204). 409 SESSION_ACTIVE nếu buổi đang chạy. */
    @DELETE("api/ai/sessions/{id}")
    Call<Void> aiDeleteSession(@Path("id") String id);

    /** Bộ nhớ gia sư về mình. */
    @GET("api/ai/memory")
    Call<AiMemory> aiMemory();

    /** Xóa bộ nhớ gia sư (204). */
    @DELETE("api/ai/memory")
    Call<Void> aiDeleteMemory();
}
