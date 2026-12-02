package com.ecom.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("message")
public class Message {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;
    /** ORDER / SYSTEM / REFUND / SHOP */
    private String type;
    private String title;
    private String content;
    private String link;
    private Integer readFlag;
    private LocalDateTime createdAt;
}
