package com.bite.common.utils;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.concurrent.TimeUnit;

@Slf4j
public class Redis {
    private StringRedisTemplate redisTemplate;

    private static final String REDIS_SPLIT = ":";
    private static final String REDIS_DEFAULT_PREFIX = "default";

    public Redis(StringRedisTemplate redisTemplate) {this.redisTemplate = redisTemplate;

    }

    public  String get(String key) {
        try {
            return key == null ? null : redisTemplate.opsForValue().get(key);
        } catch (Exception e) {
            log.error("redis get error, key:{}", key);
            return null;
        }
    }


    public boolean hasKey(String key){
        try{
            return key==null? false: redisTemplate.hasKey(key);

        }catch (Exception e){
            log.error("redis haskey error, key:{}", key);
            return false;
        }

    }


    public boolean set(String key, String value){
        try{
            //TODO
            redisTemplate.opsForValue().set(key,value);
            return true;
        }catch (Exception e){
            log.error("redis set error, key:{}, value:{}, e{}", key, value, e );
            return false;
        }
    }


    public boolean set(String key, String value, long timeout){
        try {
            //TODO 参数校验, 自行补充
            if (timeout>0){ // timeout 大于 0 时，按指定时间写入
                redisTemplate.opsForValue().set(key, value, timeout, TimeUnit.SECONDS); // 单位是秒。
            }else { // timeout 是 0 或负数时，调用上面的普通 set 方法。
                set(key, value);
            }
            return true;
        }catch (Exception e){
            log.error("redis set error, key:{}, value:{}", key, value);
            return false;
        }
    }


    public String buildKey(String prefix, String... args) {// prefix 是前缀，args 可以接收零个或多个字符串。
        //1 zhangsan    user:1:zhangsan
        if (prefix==null){
            prefix = REDIS_DEFAULT_PREFIX;
        }
        StringBuilder key = new StringBuilder();
        key.append(prefix);
        if (args!=null){
            for (String arg: args){
                key.append(REDIS_SPLIT).append(arg);
            }
        }
        return key.toString();
    }


}
