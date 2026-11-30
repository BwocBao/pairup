package com.example.pairup.network;

import java.util.List;
import java.util.Map;

/**
 * CÁC LỚP DỮ LIỆU (DTO) CỦA APP, khớp với JSON của server (Gson).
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

    // ------------------------------------------------------------------ tin nhắn

    // ------------------------------------------------------------------ mục tiêu hôm nay (chỉ phần màn Hồ sơ cần: chuỗi ngày)

    public static class PracticePeer {
        public long id;
        public String displayName;
        public String avatarUrl;              // null nếu chưa có ảnh
    }

    /** kind = "AI": có topic, peer = null. kind = "HUMAN": có peer, topic = null. */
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
        /** Số bạn bè đang online với mình lúc tải (thẻ "N bạn luyện đang online"). */
        public long onlineFriends;
    }

    /** Thân của register-token và unregister-token. */
    public static class FcmTokenRequest {
        public String fcmToken;

        public FcmTokenRequest(String fcmToken) {
            this.fcmToken = fcmToken;
        }
    }

    /** Thông tin vào phòng gọi Agora (khớp {@code agora} của server): app khởi tạo SDK bằng appId rồi vào phòng bằng channel, uid, token. */
    public static class RtcCredentials {
        public String appId;
        public String channel;
        public int uid;
        public String token;
        public String expiresAt;
    }

    /** Kết quả của các API cuộc gọi. {@code status} là trạng thái HIỆU LỰC (RINGING, ACCEPTED, ENDED, REJECTED, CANCELLED, EXPIRED, BUSY); {@code agora} chỉ có khi đang ACCEPTED. */
    public static class CallInfo {
        public String callId;
        public long conversationId;
        public String status;
        public String role;
        public Peer peer;
        public String createdAt;
        public String expiresAt;
        public String acceptedAt;
        public String endedAt;
        public Integer durationSeconds;
        public RtcCredentials agora;
        public Boolean peerMic;               // mic của NGƯỜI KIA: true bật, false tắt, null chưa báo lần nào
        public Boolean peerCamera;
    }

    /** PUT /api/calls/{id}/status: gửi trường nào đổi trường đó (phải có ít nhất một); trường null không đưa vào JSON. */
    public static class MediaStatusRequest {
        public Boolean mic;
        public Boolean camera;

        public MediaStatusRequest(Boolean mic, Boolean camera) {
            this.mic = mic;
            this.camera = camera;
        }
    }

    /**
     * Sự kiện ở {@code /user/queue/call}: INVITE, ACCEPTED, REJECTED, CANCELLED, EXPIRED, ENDED, PEER_MEDIA. {@code peer} luôn là NGƯỜI KIA; {@code agora} chỉ có ở ACCEPTED của người GỌI.
     * {@code mic} và {@code camera} chỉ có ở PEER_MEDIA: trạng thái ĐẦY ĐỦ hiện tại của người kia (không phải phần vừa đổi); null = chưa báo.
     */
    public static class CallEvent {
        public String type;
        public String callId;
        public long conversationId;
        public Peer peer;
        public String expiresAt;
        public Integer durationSeconds;
        public RtcCredentials agora;
        public Boolean mic;
        public Boolean camera;
    }

    public static class Peer {
        public long id;
        public String displayName;
        public String avatarUrl;
    }

    // ------------------------------------------------------------------ luyện với người (ghép cặp)

    /**
     * Một buổi luyện với người lạ. {@code peer} là NGƯỜI KIA; {@code topic} là chủ đề chung (null nếu không có); {@code conversationId} là cuộc trò chuyện của hai người,
     * có NGAY khi ghép xong (chat trong lúc gọi chính là chat riêng này); {@code agora} chỉ có khi buổi đang diễn ra (token mới ký cho bạn).
     * {@code peerMic}, {@code peerCamera}: mic, camera của người kia (true bật, false tắt, null chưa báo).
     */
    public static class MatchSessionInfo {
        public String sessionId;
        public String status;
        public String topic;
        public Peer peer;
        public Long conversationId;
        public Boolean peerMic;
        public Boolean peerCamera;
        public String startedAt;
        public RtcCredentials agora;
    }

    /** Trạng thái ghép cặp của mình. status: IDLE (rảnh), WAITING (đang chờ, có waitingSince), MATCHED (đang trong buổi, có session). */
    public static class MatchStateInfo {
        public String status;
        public String waitingSince;
        public MatchSessionInfo session;
    }

    /** Sự kiện ở {@code /user/queue/match}. type: MATCH_FOUND (vào phòng ngay bằng session.agora; chống trùng theo session.sessionId). */
    public static class MatchFoundEvent {
        public String type;
        public MatchSessionInfo session;
    }

    /**
     * Sự kiện ở {@code /user/queue/session}. type: PEER_DISCONNECTED, PEER_RECONNECTED, PEER_MEDIA, SESSION_ENDED. Với SESSION_ENDED: reason (END, NEXT, DISCONNECT, BANNED),
     * byPeer (true nếu NGƯỜI KIA kết thúc), durationSeconds, conversationId. Với PEER_MEDIA: mic, camera là trạng thái ĐẦY ĐỦ của người kia (null = chưa báo).
     */
    public static class SessionSignal {
        public String type;
        public String sessionId;
        public String reason;
        public Boolean byPeer;
        public Integer durationSeconds;
        public Long conversationId;
        public Boolean mic;
        public Boolean camera;
    }

    /** Kết quả khi kết thúc một buổi (màn kết thúc buổi). */
    public static class SessionSummary {
        public String sessionId;
        public String reason;
        public int durationSeconds;
        public long conversationId;
    }

    /** Bộ lọc ghép cặp. Ghép theo BẬC (A = A1 và A2, B = B1 và B2, C = C1 và C2): matchSame = cùng bậc, matchLower = bậc thấp hơn, matchHigher = bậc cao hơn. topics rỗng = chủ đề nào cũng được. */
    public static class MatchPreferences {
        public boolean matchSame;
        public boolean matchLower;
        public boolean matchHigher;
        public List<String> topics;
    }

    /** Một chủ đề muốn nói (GET /api/topics). Danh sách do admin quản lý trên server (thêm, đổi tên, ẩn, đổi thứ tự) nên app không giữ danh sách cứng. */
    public static class MatchTopic {
        public String code;
        public String name;
    }

    /** Sửa bộ lọc, từng phần: trường nào để null thì giữ nguyên. Ít nhất một cờ trình độ phải bật; tối đa 5 chủ đề. */
    public static class UpdateMatchPreferencesRequest {
        public Boolean matchSame;
        public Boolean matchLower;
        public Boolean matchHigher;
        public List<String> topics;

        public UpdateMatchPreferencesRequest(Boolean matchSame, Boolean matchLower, Boolean matchHigher, List<String> topics) {
            this.matchSame = matchSame;
            this.matchLower = matchLower;
            this.matchHigher = matchHigher;
            this.topics = topics;
        }
    }

    /** Đánh giá buổi vừa kết thúc: 1 (thích) hoặc -1 (không thích). */
    public static class RatingRequest {
        public int rating;

        public RatingRequest(int rating) {
            this.rating = rating;
        }
    }

    public static class Message {
        public long id;
        public long conversationId;
        public long senderId;
        public String content;
        public String clientMsgId;
        public String createdAt;
        public String readAt;                 // null nếu chưa đọc
        /** TEXT hoặc IMAGE. Tin cũ và tin thu hồi vẫn mang loại gốc; app cũ chưa biết trường này nên đọc null thì coi là TEXT. */
        public String type;
        /** Địa chỉ ảnh của tin IMAGE (tải bằng Glide); null với tin chữ và tin đã thu hồi. */
        public String imageUrl;
        /** Lúc sửa gần nhất (có giá trị thì hiện "đã chỉnh sửa"); null nếu chưa sửa. */
        public String editedAt;
        /** true: tin đã bị người gửi thu hồi (content rỗng, imageUrl null): hiện "Tin nhắn đã được thu hồi" ở đúng chỗ đó. */
        public boolean deleted;
    }

    /** Nội dung PUT /api/conversations/{id}/messages/{messageId}: 1 đến 1000 ký tự. */
    public static class EditMessageRequest {
        public String content;

        public EditMessageRequest(String content) {
            this.content = content;
        }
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
        /** Người kia đang online với mình (bạn bè, đang mở app, chưa tắt "Hiện trạng thái online", không chặn nhau). Người lạ luôn false. */
        public boolean peerOnline;
    }

    /** Sự kiện ở kênh /user/queue/presence: một người bạn vừa online (online = true) hoặc offline. type luôn là PRESENCE. */
    public static class PresenceEvent {
        public String type;
        public long userId;
        public boolean online;
    }

    /**
     * Một dòng ở màn Thông báo. type: FRIEND_REQUEST (còn nút Chấp nhận / Từ chối khi resolved = false), FRIEND_ACCEPTED, FRIEND_DECLINED,
     * MISSED_CALL. actor null nếu người đó đã xóa tài khoản.
     */
    public static class NotificationItem {
        public long id;
        public String type;
        public Peer actor;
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

    public static class MessagePage {
        public List<Message> messages;
        public boolean hasMore;
    }

    /** Báo cáo người dùng: reason là INSULT, HARASSMENT, SPAM hoặc OTHER; mô tả tối đa 500 ký tự, có thể để trống. */
    public static class ReportRequest {
        public long conversationId;
        public String reason;
        public String description;

        public ReportRequest(long conversationId, String reason, String description) {
            this.conversationId = conversationId;
            this.reason = reason;
            this.description = description;
        }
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

    /**
     * Sự kiện ở kênh /user/queue/dm: đọc "type" (MESSAGE, ACK, READ, TYPING, MESSAGE_EDITED, MESSAGE_DELETED) rồi dùng các trường tương ứng, còn lại là null.
     * MESSAGE_EDITED và MESSAGE_DELETED mang tin đã cập nhật ở {@code message} (thay tin cùng mã).
     */
    public static class DmEvent {
        public String type;
        public Message message;
        public Long conversationId;
        public Long readerId;
        public Long upToMessageId;
        public Long typingUserId;             // chỉ có ở TYPING: người kia đang nhập tin trong conversationId
    }

    /** Nội dung gửi tới /app/dm/typing khi người dùng đang gõ. */
    public static class DmTypingRequest {
        public long conversationId;

        public DmTypingRequest(long conversationId) {
            this.conversationId = conversationId;
        }
    }

    /** Lỗi server báo riêng cho mình ở /user/queue/errors; details.clientMsgId cho biết lỗi của tin nào. */
    public static class WsError {
        public String code;
        public String message;
        public java.util.Map<String, String> details;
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

    // ------------------------------------------------------------------ góp ý, báo lỗi

    /**
     * Góp ý hoặc báo lỗi gửi tới POST /api/feedback. {@code type} là SUGGESTION hoặc BUG; {@code content} 1 đến 2000 ký tự; {@code rating} (1 đến 5) chỉ của tab Góp ý;
     * {@code areas} (LOGIN, MATCHING, AI_TUTOR, CALL, NOTIFICATION) chỉ của tab Báo lỗi. Trường null thì không gửi.
     */
    public static class FeedbackRequest {
        public String type;
        public String content;
        public Integer rating;
        public List<String> areas;
    }

    /** Kết quả gửi góp ý: mã góp ý, dùng để đính kèm ảnh chụp màn hình ngay sau đó. */
    public static class FeedbackResponse {
        public long id;
    }

    /** Kết quả đính kèm ảnh chụp màn hình vào một góp ý. */
    public static class ScreenshotResponse {
        public long id;
        public String screenshotUrl;
    }

    // ------------------------------------------------------------------ tiến bộ, lịch sử luyện tập, hành trình trình độ

    /** GET /api/progress?days=N: chuỗi ngày, mục tiêu hôm nay, tổng thời gian nói, biểu đồ N ngày và tiến độ lên trình độ kế tiếp. */
    public static class ProgressResponse {
        public Streak streak;
        public ProgressToday today;
        public ProgressTotals totals;
        public List<ProgressDay> chart;       // cũ nhất ở đầu, đủ N ngày kết thúc ở hôm nay
        public LevelProgress level;
        public ProgressSkills skills;         // kỹ năng so với tuần trước (có thể null với server cũ)
        public AverageSkills averageSkills;   // kỹ năng trung bình các buổi AI gần đây, cho màn Hồ sơ (null với server cũ)
    }

    /** "Kỹ năng trung bình" (Hồ sơ): điểm 0..100 trung bình các buổi AI có điểm gần nhất (mặc định 10). Kỹ năng không có mẫu là null. */
    public static class AverageSkills {
        public Integer grammar;
        public Integer vocabulary;
        public Integer fluency;
        public Integer pronunciation;
        public int sessions;
    }

    /** "Kỹ năng so với tuần trước": điểm trung bình các buổi AI có điểm. Tuần thiếu dữ liệu thì số tuần đó là null, change null khi thiếu một trong hai tuần. */
    public static class ProgressSkills {
        public Skill grammar;
        public Skill vocabulary;
        public Skill fluency;
        public Skill pronunciation;
        public int sessionsThisWeek;
        public int sessionsLastWeek;
        public String thisWeekStart;
        public String lastWeekStart;
    }

    public static class Skill {
        public Integer thisWeek;
        public Integer lastWeek;
        public Integer change;                // dương là tiến bộ
    }

    public static class ProgressToday {
        public String date;
        public String state;                  // NOT_STARTED, IN_PROGRESS, ACHIEVED
        public int goalMinutes;
        public long doneSeconds;
    }

    /** Tổng số GIÂY nói. allAi và allHuman tách theo loại buổi luyện. */
    public static class ProgressTotals {
        public long weekSeconds;
        public long monthSeconds;
        public long allSeconds;
        public long allAiSeconds;
        public long allHumanSeconds;
    }

    public static class ProgressDay {
        public String date;                   // yyyy-MM-dd, giờ Việt Nam
        public int secondsAi;
        public int secondsHuman;
        public boolean goalReached;
    }

    /** Tiến độ lên trình độ kế tiếp; nextLevel null khi đã ở C2. {@code score.available = false} cho tới khi có gia sư AI chấm điểm. */
    public static class LevelProgress {
        public String currentLevel;
        public String nextLevel;
        public String since;
        public int percent;
        public LevelCondition minutes;
        public LevelCondition streak;
        public LevelCondition score;
        /** Số buổi AI đã có điểm trên số buổi cần để tính điểm trung bình. */
        public LevelCondition scoreSessions;
        /** Thời điểm sớm nhất được nâng (lần đổi trình độ gần nhất + số ngày chờ). */
        public String nextEligibleAt;
    }

    public static class LevelCondition {
        public int required;
        public int current;
        public int percent;
        public boolean available;
    }

    /** GET /api/users/me/level-history: các bước trình độ, cũ nhất ở đầu. */
    public static class LevelHistory {
        public String currentLevel;
        public String changedAt;
        public List<LevelHistoryEntry> entries;
    }

    public static class LevelHistoryEntry {
        public String fromLevel;              // null ở bước đăng ký (INITIAL)
        public String toLevel;
        public String reason;                 // INITIAL hoặc AUTO
        public String createdAt;
    }

    /** GET /api/history/matches: các buổi luyện với người (ghép ngẫu nhiên) đã kết thúc, mới nhất trước. */
    public static class MatchHistoryPage {
        public List<MatchHistoryItem> items;
        public boolean hasMore;
    }

    public static class MatchHistoryItem {
        public String sessionId;
        public Peer peer;
        public String topic;                  // null nếu hai người không có chủ đề trùng
        public String startedAt;
        public String endedAt;
        public Integer durationSeconds;       // null nếu chưa vào phòng gọi
        public String endReason;              // END, NEXT, DISCONNECT, BANNED
        public Long conversationId;
        public String friendStatus;           // NONE, REQUEST_SENT, REQUEST_RECEIVED, FRIENDS
        public Integer myRating;              // 1 (👍), -1 (👎) hoặc null nếu chưa đánh giá
    }

    // ------------------------------------------------------------------ gia sư AI

    /** Một chủ đề luyện với gia sư AI (GET /api/ai/scenarios và /recommended). */
    public static class AiScenario {
        public String id;                     // ordering_food
        public String title;
        public String level;                  // A1..C2
        public List<String> goals;            // DAILY, TRAVEL, WORK, EXAM, FUN
        public String setting;                // bối cảnh (tiếng Anh)
        public String learnerGoal;
        public String estimatedMinutes;       // "5-10"
        public boolean countsForLevel;
    }

    public static class AiSession {
        public String id;
        public String scenarioId;
        public String scenarioTitle;
        public String scenarioLevel;
        public boolean countsForLevel;
        public String mode;
        public String correctionMode;         // IMMEDIATE, END
        public String status;                 // ACTIVE, ENDED, ABANDONED
        public String startedAt;
        public String endedAt;
        public int speakingSeconds;
        public int turnCount;
        public String resumedFromId;
    }

    public static class StartAiSessionRequest {
        public String scenario;
        public String correctionMode;

        public StartAiSessionRequest(String scenario, String correctionMode) {
            this.scenario = scenario;
            this.correctionMode = correctionMode;
        }
    }

    public static class ResumeAiSessionRequest {
        public String correctionMode;

        public ResumeAiSessionRequest(String correctionMode) {
            this.correctionMode = correctionMode;
        }
    }

    /** Kết quả bắt đầu hoặc tiếp tục buổi: câu gia sư nói trước và số buổi còn lại hôm nay. */
    public static class StartedAiSession {
        public AiSession session;
        public String openingLine;
        public List<String> suggestedPhrases;
        public int remainingToday;
    }

    /** Chi tiết một buổi để xem lại hội thoại (GET /api/ai/sessions/{id}). */
    public static class AiSessionDetail {
        public AiSession session;
        public List<AiTurn> turns;            // từ đầu đến cuối
    }

    /** Một lượt: câu người học, lời đáp của gia sư, thẻ sửa lỗi. Chữ là null nếu nội dung đã bị xóa. */
    public static class AiTurn {
        public int turnIndex;
        public String learnerText;
        public String aiReply;
        /**
         * {has_error, error_count, error_type, corrected, explanation_vi, confidence}; null hoặc JsonNull nếu chưa có. Kiểu JsonElement (không phải JsonObject)
         * vì Gson ném lỗi khi gặp {@code "correction": null} ở trường JsonObject, làm hỏng cả danh sách lượt.
         */
        public com.google.gson.JsonElement correction;
    }

    public static class AiSessionPage {
        public List<AiSession> items;
        public boolean hasMore;
    }

    /** Nhận xét cuối buổi. status: PENDING (hỏi lại sau vài giây), OK, INSUFFICIENT (chưa đủ dữ liệu), FAILED. Điểm null khi status khác OK. */
    public static class AiFeedback {
        public String status;
        public Integer scoreTotal;
        public Integer scoreGrammar;
        public Integer scoreVocab;
        public Integer scoreFluency;
        public Integer scorePronunciation;
        public String label;
        public Double wpm;
        public Integer wordCount;
        public Integer errorCount;
        public List<AiFeedbackError> errors;
        public String vocabCommentVi;
        public List<AiNewWord> newWords;
        public List<String> strengths;
        public List<AiRecurringError> recurringErrors;
        public String suggestion;
        public Integer previousScore;
        public Integer deltaVsPrevious;
        public AiLevelUp levelUp;
    }

    public static class AiFeedbackError {
        public String original;
        public String corrected;
        public String explanationVi;
    }

    public static class AiNewWord {
        public String word;
        public String meaningVi;
        public String example;
    }

    public static class AiRecurringError {
        public String type;
        public String example;
        public String tipVi;
    }

    public static class AiLevelUp {
        public String fromLevel;
        public String toLevel;
    }

    /** Bộ nhớ gia sư (GET /api/ai/memory): ghi chú của gia sư về người học. summary là TIẾNG ANH; null khi chưa có. */
    public static class AiMemory {
        public boolean enabled;
        public String summary;
        public List<String> frequentErrors;
        public List<String> vocabToReview;
        public List<String> interests;
        public String updatedAt;
    }

    /** Nội dung gửi tới /app/ai/say. */
    public static class AiSayRequest {
        public String sessionId;
        public String text;
        public Double sttConfidence;          // 0..1, null nếu máy không cho
        public Double speakingSeconds;
        public String clientTurnId;

        public AiSayRequest(String sessionId, String text, Double sttConfidence, Double speakingSeconds, String clientTurnId) {
            this.sessionId = sessionId;
            this.text = text;
            this.sttConfidence = sttConfidence;
            this.speakingSeconds = speakingSeconds;
            this.clientTurnId = clientTurnId;
        }
    }

    /** Nội dung gửi tới /app/ai/hint và /app/ai/interrupt. */
    public static class AiSessionRef {
        public String sessionId;

        public AiSessionRef(String sessionId) {
            this.sessionId = sessionId;
        }
    }

    public static class AiHintSuggestion {
        public String text;
        public String noteVi;                 // có thể null (gợi ý lấy từ kịch bản)
    }

    /**
     * Sự kiện ở /user/queue/ai: ACK, REPLY_SENTENCE, REPLY_END, CORRECTION, HINT, INTERRUPTED, LIMIT_REACHED, ERROR.
     * Trường không dùng cho loại sự kiện đó là null (server bỏ khỏi JSON).
     */
    public static class AiEvent {
        public String type;
        public String sessionId;
        public Integer turnIndex;
        public String clientTurnId;
        public Integer index;
        public String text;
        public Integer sentenceCount;
        public String code;
        public String message;
        public String original;
        public String corrected;
        public String explanationVi;
        public String errorType;
        public List<String> phrases;
        public String reason;
        public Boolean cancelled;
        public List<AiHintSuggestion> suggestions;
        public String source;                 // AI hoặc SCENARIO (HINT)
    }
}
