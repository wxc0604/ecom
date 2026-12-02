package com.ecom.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 会话消息：user / assistant（tool 日志不入库，避免质检时干扰）。 */
@Data
@TableName("chat_message")
public class ChatMessage {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String sessionId;
    private String role;
    private String content;
    private Integer tokensIn;
    private Integer tokensOut;
    private LocalDateTime createdAt;
}
