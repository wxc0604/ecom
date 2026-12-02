package com.ecom.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** AI 客服会话（sessionId 由前端生成/后端生成）。 */
@Data
@TableName("chat_session")
public class ChatSession {

    @TableId(type = IdType.INPUT)
    private String id;

    private Long userId;
    private String title;
    private LocalDateTime createdAt;
}
