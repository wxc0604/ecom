package com.ecom.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("user")
public class User {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String phone;
    private String nickname;
    private String avatar;

    /** 永远不返回给前端 */
    @JsonIgnore
    private String passwordHash;

    /** NORMAL / SILVER / GOLD */
    private String level;

    /** USER / MERCHANT / ADMIN */
    private String role;

    private Integer points;
    /** 账户余额 */
    private java.math.BigDecimal balance;
    private Integer status;
    private LocalDateTime createdAt;
}
