package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductAttribute;
import com.serp.domain.inventory.ProductRelation;
import com.serp.repository.ProductAttributeRepository;
import com.serp.repository.ProductRelationRepository;
import com.serp.repository.ProductRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S1a - ürün kartı: özellikler, varyant grubu, ilişkili ürünler (tümü "kaydet = tam liste" semantiği). */
@Service
public class ProductCommerceService {

    static final Set<String> RELATION_TYPES = Set.of("SIMILAR", "COMPLEMENTARY", "UPGRADE", "GENERAL");
    private static final int MAX_ATTRIBUTES = 50;
    private static final int MAX_RELATIONS = 100;

    public record AttributeDto(String name, String value) {}

    public record RelationDto(Long relatedProductId, String relationType) {}

    public record CommerceDto(String variantGroup, List<AttributeDto> attributes, List<RelationDto> relations, java.math.BigDecimal desi) {
        public CommerceDto(String variantGroup, List<AttributeDto> attributes, List<RelationDto> relations) {
            this(variantGroup, attributes, relations, null);
        }
    }

    private final ProductRepository productRepository;
    private final ProductAttributeRepository attributeRepository;
    private final ProductRelationRepository relationRepository;

    public ProductCommerceService(ProductRepository productRepository, ProductAttributeRepository attributeRepository,
            ProductRelationRepository relationRepository) {
        this.productRepository = productRepository;
        this.attributeRepository = attributeRepository;
        this.relationRepository = relationRepository;
    }

    @Transactional(readOnly = true)
    public CommerceDto get(Long companyId, Long productId) {
        Product p = product(companyId, productId);
        return new CommerceDto(p.getVariantGroup(),
                attributeRepository.findByCompanyIdAndProductIdOrderBySortOrderAsc(companyId, productId).stream()
                        .map(a -> new AttributeDto(a.getName(), a.getValue())).toList(),
                relationRepository.findByCompanyIdAndProductIdOrderBySortOrderAsc(companyId, productId).stream()
                        .map(r -> new RelationDto(r.getRelatedProductId(), r.getRelationType())).toList(),
                p.getDesi());
    }

    @Transactional
    public CommerceDto save(Long companyId, Long productId, CommerceDto req) {
        Product p = product(companyId, productId);
        List<AttributeDto> attributes = req.attributes() == null ? List.of() : req.attributes();
        List<RelationDto> relations = req.relations() == null ? List.of() : req.relations();
        if (attributes.size() > MAX_ATTRIBUTES || relations.size() > MAX_RELATIONS) {
            throw new BusinessRuleViolationException("En fazla " + MAX_ATTRIBUTES + " özellik ve " + MAX_RELATIONS
                    + " ilişkili ürün tanımlanabilir.");
        }
        String group = req.variantGroup() == null ? "" : req.variantGroup().trim();
        if (group.length() > 100) {
            throw new BusinessRuleViolationException("Varyant grubu en fazla 100 karakter olabilir.");
        }
        p.setVariantGroup(group.isEmpty() ? null : group);
        if (req.desi() != null && (req.desi().signum() < 0 || req.desi().compareTo(new java.math.BigDecimal("100000")) > 0)) {
            throw new BusinessRuleViolationException("Desi 0 ile 100000 arasında olmalıdır.");
        }
        p.setDesi(req.desi());
        productRepository.save(p);

        // bkz. Strix: silme sonrası aynı anahtarla yeniden kayıtta flush (tekil kısıt)
        attributeRepository.deleteByCompanyIdAndProductId(companyId, productId);
        relationRepository.deleteByCompanyIdAndProductId(companyId, productId);
        attributeRepository.flush();

        Set<String> seenNames = new HashSet<>();
        int order = 0;
        for (AttributeDto a : attributes) {
            String name = a.name() == null ? "" : a.name().trim();
            String value = a.value() == null ? "" : a.value().trim();
            if (name.isEmpty() || value.isEmpty() || name.length() > 100 || value.length() > 255) {
                throw new BusinessRuleViolationException("Özellik adı (en fazla 100) ve değeri (en fazla 255 karakter) zorunludur.");
            }
            if (!seenNames.add(name.toLowerCase())) {
                throw new BusinessRuleViolationException("Özellik tekrarlandı: " + name);
            }
            ProductAttribute e = new ProductAttribute();
            e.setCompanyId(companyId);
            e.setProductId(productId);
            e.setName(name);
            e.setValue(value);
            e.setSortOrder(order++);
            attributeRepository.save(e);
        }

        Set<String> seenRelations = new HashSet<>();
        order = 0;
        for (RelationDto r : relations) {
            if (r.relatedProductId() == null || !RELATION_TYPES.contains(r.relationType())) {
                throw new BusinessRuleViolationException("İlişkili ürün ve geçerli bir ilişki türü zorunludur.");
            }
            if (r.relatedProductId().equals(productId)) {
                throw new BusinessRuleViolationException("Bir ürün kendisiyle ilişkilendirilemez.");
            }
            if (!seenRelations.add(r.relatedProductId() + ":" + r.relationType())) {
                throw new BusinessRuleViolationException("İlişki tekrarlandı: ürün " + r.relatedProductId() + " / " + r.relationType());
            }
            product(companyId, r.relatedProductId());
            ProductRelation e = new ProductRelation();
            e.setCompanyId(companyId);
            e.setProductId(productId);
            e.setRelatedProductId(r.relatedProductId());
            e.setRelationType(r.relationType());
            e.setSortOrder(order++);
            relationRepository.save(e);
        }
        return get(companyId, productId);
    }

    private Product product(Long companyId, Long productId) {
        return productRepository.findByIdAndCompanyIdAndIsDeletedFalse(productId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Ürün bulunamadı: id=" + productId));
    }
}
