package com.pairup.chat.dto;

/**
 * Sự kiện server đẩy cho app ở kênh riêng /user/queue/dm. Một lớp chung: đọc trường "type" để biết loại và trường nào có giá trị
 * (các trường không dùng là null):
 *
 *   type = "MESSAGE" : người kia gửi tin cho mình. Có: message.
 *   type = "ACK"     : server đã ghi tin MÌNH gửi. Có: message (kèm id và createdAt chính thức). App đối chiếu theo message.clientMsgId.
 *                      Mọi thiết bị khác của mình cũng nhận ACK, hiểu là "mình vừa gửi tin này từ máy khác".
 *   type = "READ"    : người kia đã đọc tin của mình. Có: conversationId, readerId, upToMessageId (mọi tin của mình có mã tới đó đã được đọc).
 *   type = "TYPING"  : người kia đang nhập tin. Có: conversationId, typingUserId. Chỉ báo tức thời, không lưu: app hiện "đang nhập..." rồi tự tắt sau khoảng 5 giây
 *                      nếu không có sự kiện mới (hoặc ngay khi nhận MESSAGE của người đó).
 *   type = "MESSAGE_EDITED"  : một tin vừa được SỬA (của người kia, hoặc của mình từ máy khác). Có: message (nội dung mới, editedAt có giá trị). App thay tin cùng id.
 *   type = "MESSAGE_DELETED" : một tin vừa được THU HỒI. Có: message (deleted = true, không còn nội dung hay ảnh). App giữ chỗ tin cùng id và hiện "Tin nhắn đã được thu hồi".
 *                      Hai sự kiện này gửi cho CẢ HAI người (mọi thiết bị), kể cả người vừa sửa hoặc thu hồi (các máy khác của họ cần cập nhật; máy vừa bấm đã có kết quả trong phản hồi API).
 */
public record DmEvent(String type, MessageResponse message, Long conversationId, Long readerId, Long upToMessageId, Long typingUserId) {

    public static DmEvent message(MessageResponse m) {
        return new DmEvent("MESSAGE", m, m.conversationId(), null, null, null);
    }

    public static DmEvent ack(MessageResponse m) {
        return new DmEvent("ACK", m, m.conversationId(), null, null, null);
    }

    public static DmEvent read(Long conversationId, Long readerId, Long upToMessageId) {
        return new DmEvent("READ", null, conversationId, readerId, upToMessageId, null);
    }

    public static DmEvent typing(Long conversationId, Long typingUserId) {
        return new DmEvent("TYPING", null, conversationId, null, null, typingUserId);
    }

    public static DmEvent edited(MessageResponse m) {
        return new DmEvent("MESSAGE_EDITED", m, m.conversationId(), null, null, null);
    }

    public static DmEvent deleted(MessageResponse m) {
        return new DmEvent("MESSAGE_DELETED", m, m.conversationId(), null, null, null);
    }
}
