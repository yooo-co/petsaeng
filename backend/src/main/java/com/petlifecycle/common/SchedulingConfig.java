package com.petlifecycle.common;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 공공데이터 동기화 같은 정기 작업. 서버 시작 시 동기화는 응답을 막지 않도록 비동기로 돈다. */
@Configuration
@EnableScheduling
@EnableAsync
class SchedulingConfig {}
