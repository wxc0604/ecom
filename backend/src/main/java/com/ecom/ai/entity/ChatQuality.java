package com.ecom.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** AI 客服质检结果。 */
@Data
@TableName("chat_quality")
public class ChatQuality {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String sessionId;
    private Long userId;
    private Integer score;
    private Integer accuracy;
    private Integer resolution;
    private Integer attitude;
    private Integer efficiency;
    private String tags;
    private String summary;
    private String suggestion;
    private Integer messageCount;
    private LocalDateTime createdAt;
}
