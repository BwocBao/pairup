package com.pairup.reference;

import java.util.List;
import java.util.Map;

/**
 * CÁC LỚP DỮ LIỆU (DTO) MẪU CHO APP ANDROID, khớp với JSON của server (Gson). Copy vào dự án Android (đổi tên gói).
 * Quy ước: thời gian là chuỗi ISO-8601 giờ UTC (ví dụ "2026-10-26T08:30:00Z"); app tự đổi sang giờ máy khi hiển thị.
 * Trường để null thì Gson KHÔNG gửi lên, nên các lớp "Update..." dùng cho sửa TỪNG PHẦN (chỉ gửi trường nào có giá trị).
 * Chỉ gồm các API ĐÃ LÀM. API chưa làm sẽ được thêm khi có.
 */
public final class ApiModels {

    private ApiModels() {
    }

    // ------------------------------------------------------------------ lỗi

    /** Mọi lỗi của server đều có dạng này (xem ApiErrors.parse). details chỉ có khi code = VALIDATION_ERROR (tên trường -> lý do). */
    public static class ApiError {
        public String code;
        public String message;
        public Map<String, String> details;
    }

    // ------------------------------------------------------------------ tài khoản

    public static class RegisterRequest {
        public String email;
        public String password;
        public String displayName;
        public String level;                  // "A1", "B1" hoặc "C1"
        public List<String> goals;            // tùy chọn: DAILY, TRAVEL, WORK, EXAM, FUN
        public Integer dailyGoalMinutes;      // tùy chọn: 5, 10, 15, 30

        public RegisterRequest(String email, String password, String displayName, String level) {
            this.email = email;
            this.password = password;
            this.displayName = displayName;
            this.level = level;
        }
    }

    public static class RegisterResponse {
        public String email;
        public boolean verificationRequired;
        public long codeExpiresInSeconds;
        public long resendAfterSeconds;
    }

    public static class VerifyEmailRequest {
        public String email;
        public String code;
        public String deviceName;

        public VerifyEmailRequest(String email, String code, String deviceName) {
            this.email = email;
            this.code = code;
            this.deviceName = deviceName;
        }
    }

    public static class EmailRequest {
        public String email;

        public EmailRequest(String email) {
            this.email = email;
        }
    }

    public static class VerifyResetCodeRequest {
        public String email;
        public String code;

        public VerifyResetCodeRequest(String email, String code) {
            this.email = email;
            this.code = code;
        }
    }

    public static class ResetTokenResponse {
        public String resetToken;
        public long expiresInSeconds;
    }

    public static class ResetPasswordRequest {
        public String resetToken;
        public String newPassword;

        public ResetPasswordRequest(String resetToken, String newPassword) {
            this.resetToken = resetToken;
            this.newPassword = newPassword;
        }
    }

    public static class LoginRequest {
        public String email;
        public String password;
        public String deviceName;

        public LoginRequest(String email, String password, String deviceName) {
            this.email = email;
            this.password = password;
            this.deviceName = deviceName;
        }
    }

    public static class RefreshRequest {
        public String refreshToken;

        public RefreshRequest(String refreshToken) {
            this.refreshToken = refreshToken;
        }
    }

    public static class AuthResponse {
        public String accessToken;
        public long expiresIn;
        public String refreshToken;
        public User user;
    }

    public static class ChangePasswordRequest {
        public String currentPassword;
        public String newPassword;
        public String deviceName;

        public ChangePasswordRequest(String currentPassword, String newPassword, String deviceName) {
            this.currentPassword = currentPassword;
            this.newPassword = newPassword;
            this.deviceName = deviceName;
        }
    }

    public static class Session {
        public String familyId;
        public String deviceName;
        public String lastActiveAt;
        public boolean current;
    }

    // ------------------------------------------------------------------ hồ sơ, cài đặt

    public static class User {
        public long id;
        public String email;
        public String displayName;
        public String level;
        public List<String> goals;
        public int dailyGoalMinutes;
        public String avatarUrl;              // null nếu chưa có ảnh
    }

    /** Sửa từng phần: chỉ trường nào khác null mới được gửi. */
    public static class UpdateProfileRequest {
        public String displayName;
        public List<String> goals;
        public Integer dailyGoalMinutes;
    }

    public static class Settings {
        public boolean reminderEnabled;
        public String reminderTime;           // "HH:mm:ss", null nếu chưa đặt
        public int reminderDays;              // mặt nạ bit: bit0 = Thứ 2 ... bit6 = Chủ nhật
        public double aiSpeed;                // 0.75, 1.0 hoặc 1.25
        public boolean aiShowSubtitle;
        public boolean aiShowTranslation;
        public boolean showOnline;
        public boolean allowInvites;
        public boolean aiMemoryEnabled;
        public boolean pushEnabled;
    }

    /** Sửa từng phần: chỉ trường nào khác null mới được gửi. */
    public static class UpdateSettingsRequest {
        public Boolean reminderEnabled;
        public String reminderTime;           // "HH:mm"
        public Integer reminderDays;
        public Double aiSpeed;
        public Boolean aiShowSubtitle;
        public Boolean aiShowTranslation;
        public Boolean showOnline;
        public Boolean allowInvites;
        public Boolean aiMemoryEnabled;
        public Boolean pushEnabled;
    }

    // ------------------------------------------------------------------ kết bạn

    /** Người kia trong một sự kiện kết bạn. */
    public static class FriendUser {
        public long id;
        public String displayName;
        public String avatarUrl;              // null nếu chưa có ảnh
    }

    /**
     * Sự kiện ở kênh /user/queue/friend. type: FRIEND_REQUEST (người kia muốn kết bạn: popup Chấp nhận / Từ chối), FRIEND_ACCEPTED (hai bạn đã là bạn,
     * cả hai nhận), FRIEND_DECLINED (người kia từ chối). user luôn là NGƯỜI KIA từ góc nhìn của người nhận.
     */
    public static class FriendEvent {
        public String type;
        public long conversationId;
        public FriendUser user;
    }

    // ------------------------------------------------------------------ gọi video cho bạn bè

    /** Thông tin vào phòng gọi Agora: appId để khởi tạo SDK, rồi joinChannel(token, channel, uid). uid PHẢI đúng số này. token rỗng nếu server chưa bật chứng chỉ (chỉ khi thử). */
    public static class RtcCredentials {
        public String appId;
        public String channel;
        public int uid;
        public String token;
        public String expiresAt;              // gọi lại GET /api/calls/{id} trước lúc này để lấy token mới
    }

    /**
     * Trạng thái một cuộc gọi. status: RINGING, ACCEPTED, ENDED, REJECTED, CANCELLED, EXPIRED, BUSY. role: CALLER hoặc CALLEE. peer là NGƯỜI KIA.
     * agora chỉ có khi status = ACCEPTED (token mới ký cho bạn); các trạng thái khác là null.
     */
    public static class CallInfo {
        public String callId;
        public long conversationId;
        public String status;
        public String role;
        public PracticePeer peer;
        public String createdAt;
        public String expiresAt;              // hết hạn đổ chuông: đếm ngược trên màn "Đang mời..."
        public String acceptedAt;             // null nếu chưa ai nhận
        public String endedAt;                // null nếu chưa kết thúc
        public Integer durationSeconds;       // null nếu chưa được nhận hoặc chưa kết thúc
        public RtcCredentials agora;
    }

    /**
     * Sự kiện ở kênh /user/queue/call. type: INVITE (có người gọi: popup + chuông), ACCEPTED (đã nhận; người gọi nhận kèm agora để vào phòng),
     * REJECTED, CANCELLED, EXPIRED, ENDED. peer là NGƯỜI KIA từ góc nhìn của người nhận. Chống trùng theo callId (thông báo đẩy FCM có thể tới cùng lúc).
     */
    public static class CallEvent {
        public String type;
        public String callId;
        public long conversationId;
        public PracticePeer peer;
        public String expiresAt;              // chỉ có ở INVITE
        public Integer durationSeconds;       // chỉ có ở ENDED
        public RtcCredentials agora;          // chỉ có ở ACCEPTED gửi cho NGƯỜI GỌI
    }

    /** Gửi mã thiết bị FCM của máy này (đăng ký để nhận cuộc gọi khi app tắt) hoặc xóa nó (đăng xuất). */
    public static class RegisterTokenRequest {
        public String fcmToken;

        public RegisterTokenRequest(String fcmToken) {
            this.fcmToken = fcmToken;
        }
    }

    // ------------------------------------------------------------------ luyện với người (ghép cặp)

    /**
     * Một buổi luyện với người lạ. status: ACTIVE hoặc ENDED. peer là NGƯỜI KIA. topic là chủ đề chung (null nếu không có).
     * agora chỉ có khi ACTIVE (token mới ký cho bạn): dùng để vào phòng, tương tự cuộc gọi bạn bè.
     */
    public static class MatchSession {
        public String sessionId;
        public String status;
        public String topic;
        public PracticePeer peer;
        public Long conversationId;          // cuộc trò chuyện của hai người, có ngay khi ghép xong: chat trong lúc gọi chính là chat riêng này (/app/dm/send)
        public Boolean peerMic;              // mic của NGƯỜI KIA: true bật, false tắt, null chưa báo (khôi phục khi mở lại app; đang trong buổi theo dõi bằng PEER_MEDIA)
        public Boolean peerCamera;
        public String startedAt;
        public RtcCredentials agora;
    }

    /** Trạng thái ghép cặp. status: IDLE (rảnh), WAITING (đang chờ, có waitingSince), MATCHED (đang trong buổi, có session). */
    public static class MatchState {
        public String status;
        public String waitingSince;
        public MatchSession session;
    }

    /** Sự kiện ở kênh /user/queue/match. type: MATCH_FOUND (vào phòng ngay bằng session.agora; chống trùng theo session.sessionId). */
    public static class MatchEvent {
        public String type;
        public MatchSession session;
    }

    /**
     * Sự kiện ở kênh /user/queue/session. type: PEER_DISCONNECTED, PEER_RECONNECTED, SESSION_ENDED. Với SESSION_ENDED: reason (END, NEXT, DISCONNECT),
     * byPeer (true nếu NGƯỜI KIA kết thúc), durationSeconds, conversationId (dùng cho Lưu bạn luyện, nhắn tin, chặn).
     */
    public static class SessionEvent {
        public String type;
        public String sessionId;
        public String reason;
        public Boolean byPeer;
        public Integer durationSeconds;
        public Long conversationId;
        public Boolean mic;                  // chỉ có ở PEER_MEDIA: mic của NGƯỜI KIA (true bật, false tắt, null chưa báo)
        public Boolean camera;
    }

    /** Kết quả khi kết thúc một buổi (màn kết thúc buổi). */
    public static class SessionSummary {
        public String sessionId;
        public String reason;
        public int durationSeconds;
        public long conversationId;
    }

    /** Bộ lọc ghép cặp. topics rỗng = chủ đề nào cũng được. */
    public static class MatchPreferences {
        public boolean matchSame;
        public boolean matchLower;
        public boolean matchHigher;
        public List<String> topics;
    }

    /** Sửa bộ lọc, từng phần: trường nào để null thì giữ nguyên. Ít nhất một cờ trình độ phải bật; tối đa 5 chủ đề (mã trong topics()). */
    public static class UpdateMatchPreferencesRequest {
        public Boolean matchSame;
        public Boolean matchLower;
        public Boolean matchHigher;
        public List<String> topics;
    }

    /** Báo mic/camera của mình, từng phần: trường nào để null thì giữ nguyên; phải có ít nhất một. */
    public static class MediaStatusRequest {
        public Boolean mic;
        public Boolean camera;

        public MediaStatusRequest(Boolean mic, Boolean camera) {
            this.mic = mic;
            this.camera = camera;
        }
    }

    /** Đánh giá buổi: 1 (👍) hoặc -1 (👎). */
    public static class RatingRequest {
        public int rating;

        public RatingRequest(int rating) {
            this.rating = rating;
        }
    }

    /**
     * Báo cáo người kia. Gửi ĐÚNG MỘT trong sessionId (buổi ghép cặp) và conversationId (khung chat). reason: INSULT, HARASSMENT, SPAM, OTHER.
     * description không bắt buộc, tối đa 500 ký tự.
     */
    public static class ReportRequest {
        public String sessionId;
        public Long conversationId;
        public String reason;
        public String description;
    }

    /** Báo cáo vừa gửi; status luôn là PENDING (chờ quản trị viên). */
    public static class ReportResponse {
        public long id;
        public String status;
    }

    /** Một chủ đề: code để lưu bộ lọc, name để hiển thị. */
    public static class Topic {
        public String code;
        public String name;
    }

    // ------------------------------------------------------------------ thông báo

    /**
     * Một dòng ở màn Thông báo. type: FRIEND_REQUEST (còn nút Chấp nhận / Từ chối khi resolved = false), FRIEND_ACCEPTED, FRIEND_DECLINED,
     * MISSED_CALL (nút "Mời luyện lại" = startCall(conversationId)). actor null nếu người đó đã xóa tài khoản.
     */
    public static class NotificationItem {
        public long id;
        public String type;
        public PracticePeer actor;
        public Long conversationId;
        public boolean resolved;
        public boolean read;
        public String createdAt;
    }

    /** Một trang thông báo, mới nhất trước. hasMore = true thì gọi tiếp với before = id của dòng CUỐI. unreadCount là tổng số chưa đọc của cả tài khoản. */
    public static class NotificationPage {
        public List<NotificationItem> items;
        public boolean hasMore;
        public long unreadCount;
    }

    // ------------------------------------------------------------------ mục tiêu hôm nay

    public static class PracticePeer {
        public long id;
        public String displayName;
        public String avatarUrl;              // null nếu chưa có ảnh
    }

    /** kind = "AI": có topic, peer = null. kind = "HUMAN": có peer, topic = null (peer cũng null nếu người kia đã xóa tài khoản). */
    public static class PracticeSession {
        public long id;
        public String kind;                   // "AI" hoặc "HUMAN"
        public String topic;
        public PracticePeer peer;
        public int durationSeconds;
        public String startedAt;
    }

    public static class Streak {
        public int current;
        public int best;
        public boolean atRisk;                // chuỗi đang có nhưng hôm nay chưa đạt
    }

    /** state: "NOT_STARTED" (Chưa đạt), "IN_PROGRESS" (Đang đạt), "ACHIEVED" (Đã đạt). */
    public static class GoalToday {
        public String date;
        public String state;
        public int goalMinutes;
        public long doneSeconds;
        public Streak streak;
        public List<PracticeSession> sessions;
    }

    /** CHỈ để thử khi chưa có gia sư AI / gọi video (backend phải bật PRACTICE_DEV). */
    public static class DevPracticeRequest {
        public String kind;                   // "AI" hoặc "HUMAN"
        public String topic;                  // bắt buộc khi AI
        public Long peerId;                   // bắt buộc khi HUMAN
        public int seconds;
        public Integer daysAgo;               // tùy chọn: buổi này cách đây mấy ngày (0 đến 60)

        public DevPracticeRequest(String kind, String topic, Long peerId, int seconds, Integer daysAgo) {
            this.kind = kind;
            this.topic = topic;
            this.peerId = peerId;
            this.seconds = seconds;
            this.daysAgo = daysAgo;
        }
    }

    public static class DevPracticeResponse {
        public boolean counted;               // false nếu dưới 30 giây
        public GoalToday today;
    }

    // ------------------------------------------------------------------ tin nhắn

    public static class Peer {
        public long id;
        public String displayName;
        public String avatarUrl;
    }

    public static class Message {
        public long id;
        public long conversationId;
        public long senderId;
        public String content;
        public String clientMsgId;
        public String createdAt;
        public String readAt;                 // null nếu chưa đọc
    }

    public static class Conversation {
        public long id;
        public Peer peer;
        public Message lastMessage;           // null nếu chưa có tin
        public long unreadCount;
        public String friendStatus;           // NONE, REQUEST_SENT, REQUEST_RECEIVED, FRIENDS
        public String blockStatus;            // NONE, BLOCKED_BY_ME, BLOCKED_ME
        public String lastMessageAt;
        public String createdAt;
    }

    public static class MessagePage {
        public List<Message> messages;
        public boolean hasMore;
    }

    public static class MarkReadRequest {
        public long upToMessageId;

        public MarkReadRequest(long upToMessageId) {
            this.upToMessageId = upToMessageId;
        }
    }

    public static class MarkReadResponse {
        public int readCount;
    }

    /** Sự kiện ở kênh /user/queue/dm: đọc "type" (MESSAGE, ACK, READ) rồi dùng các trường tương ứng, còn lại là null. */
    public static class DmEvent {
        public String type;
        public Message message;
        public Long conversationId;
        public Long readerId;
        public Long upToMessageId;
        public Long typingUserId;             // chỉ có ở TYPING: người kia đang nhập tin trong conversationId (hiện "đang nhập..." rồi tự tắt sau khoảng 5 giây)
    }

    /** Nội dung gửi tới /app/dm/send. */
    public static class DmSendRequest {
        public long conversationId;
        public String clientMsgId;
        public String content;

        public DmSendRequest(long conversationId, String clientMsgId, String content) {
            this.conversationId = conversationId;
            this.clientMsgId = clientMsgId;
            this.content = content;
        }
    }
}
