package com.ecom.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** AI 对一条评价的情感分析结果。 */
@Data
@TableName("review_analysis")
public class ReviewAnalysis {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long reviewId;

    /** POSITIVE / NEUTRAL / NEGATIVE */
    private String sentiment;

    /** LOW / MEDIUM / HIGH */
    private String riskLevel;

    /** 问题标签，逗号分隔 */
    private String tags;

    private String summary;
    private String suggestedReply;
    private LocalDateTime createdAt;
}
