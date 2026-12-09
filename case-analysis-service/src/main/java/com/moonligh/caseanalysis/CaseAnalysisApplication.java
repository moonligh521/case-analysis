package com.moonligh.caseanalysis;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
@MapperScan(basePackages = "com.moonligh.caseanalysis", annotationClass = org.apache.ibatis.annotations.Mapper.class)
public class CaseAnalysisApplication {

    public static void main(String[] args) {
        SpringApplication.run(CaseAnalysisApplication.class, args);
    }
}
