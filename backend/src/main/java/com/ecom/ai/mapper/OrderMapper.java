package com.ecom.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ecom.ai.entity.Order;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OrderMapper extends BaseMapper<Order> {
}
