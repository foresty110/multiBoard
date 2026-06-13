package com.ebrain.multiboard;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.ebrain.multiboard")
public class MultiBoardApplication {
    public static void main(String[] args) {
        SpringApplication.run(MultiBoardApplication.class, args);
    }
}
