package com.ecom.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ecom.ai.entity.CartItem;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CartItemMapper extends BaseMapper<CartItem> {
}
