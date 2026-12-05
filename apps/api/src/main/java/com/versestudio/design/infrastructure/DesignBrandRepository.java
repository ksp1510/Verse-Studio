package com.versestudio.design.infrastructure;

import com.versestudio.design.domain.DesignBrand;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface DesignBrandRepository extends MongoRepository<DesignBrand, String> {
}
