package com.pairup.chat.dto;

/**
 * Sự kiện server đẩy cho app ở kênh riêng /user/queue/dm. Một lớp chung: đọc trường "type" để biết loại và trường nào có giá trị
 * (các trường không dùng là null):
 *
 *   type = "MESSAGE" : người kia gửi tin cho mình. Có: message.
 *   type = "ACK"     : server đã ghi tin MÌNH gửi. Có: message (kèm id và createdAt chính thức). App đối chiếu theo message.clientMsgId.
 *                      Mọi thiết bị khác của mình cũng nhận ACK, hiểu là "mình vừa gửi tin này từ máy khác".
 *   type = "READ"    : người kia đã đọc tin của mình. Có: conversationId, readerId, upToMessageId (mọi tin của mình có mã tới đó đã được đọc).
 */
public record DmEvent(String type, MessageResponse message, Long conversationId, Long readerId, Long upToMessageId) {

    public static DmEvent message(MessageResponse m) {
        return new DmEvent("MESSAGE", m, m.conversationId(), null, null);
    }

    public static DmEvent ack(MessageResponse m) {
        return new DmEvent("ACK", m, m.conversationId(), null, null);
    }

    public static DmEvent read(Long conversationId, Long readerId, Long upToMessageId) {
        return new DmEvent("READ", null, conversationId, readerId, upToMessageId);
    }
}
