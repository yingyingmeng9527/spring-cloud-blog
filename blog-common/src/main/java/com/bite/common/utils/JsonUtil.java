package com.bite.common.utils;

import com.alibaba.fastjson2.JSON;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;


@Slf4j
// 定义 JsonUtil 工具类。类名后的 <T> 和下面静态方法声明的 <T> 各自独立。
public class JsonUtil<T> {
    /**
     * 字符串转对象
     */
    // static 表示可以直接用 JsonUtil 调用。<T> 声明类型变量，后面的 T 是返回类型。
    // json 是待转换的字符串，clazz 是目标类。例如传入 User.class，T 就是 User。
    public static <T> T parseJson(String json, Class<T> clazz){
        if (!StringUtils.hasLength(json) || clazz==null){
            return null;
        }
        try{
            return JSON.parseObject(json, clazz);
        }catch (Exception e){
            log.error("JsonUtil parseJson error, e:", e);
            //TODO
            //异常时处理逻辑，看需求决定是否抛出异常
            return null;
        }
    }

    /**
     * 对象转字符串
     */
    public static String toJson(Object o){
        try {
            return o==null? null: JSON.toJSONString(o);
        }catch (Exception e){
            log.error("JsonUtil toJson error, e:", e);
            //TODO
            //异常处理逻辑，看需求决定是否抛出异常
            return null;
        }
    }
}
