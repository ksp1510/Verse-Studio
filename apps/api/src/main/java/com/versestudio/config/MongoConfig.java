package com.versestudio.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.config.EnableMongoAuditing;

/** Enables @CreatedDate / @LastModifiedDate on documents. */
@Configuration(proxyBeanMethods = false)
@EnableMongoAuditing
public class MongoConfig {
}
