package com.ecom.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 秒杀抢购记录。
 *
 * (activity_id, user_id) 唯一：数据库层的「一人一单」兜底。
 * 状态：QUEUED 已抢到名额、异步落单中 → SUCCESS 订单已创建
 *      FAILED 落单失败（库存已回补 Redis）→ CANCELLED 订单取消后名额已归还
 */
@Data
@TableName("seckill_record")
public class SeckillRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long activityId;
    private Long userId;
    private String orderNo;
    private String status;
    private String failReason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
