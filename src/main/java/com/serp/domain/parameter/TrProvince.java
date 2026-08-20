package com.serp.domain.parameter;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS.md madde 34, V14 migration. Turkiye'nin 81 ili - statik,
 * degismeyen idari referans veri (butun company_id'ler icin ortak, company
 * scoping yok). Adres formlarindaki cascading Il/Ilce dropdown'lari icindir.
 */
@Entity
@Table(name = "tr_provinces")
@Getter
@Setter
@NoArgsConstructor
public class TrProvince {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plate_code", nullable = false, unique = true, length = 2)
    private String plateCode;

    @Column(name = "name", nullable = false, length = 50)
    private String name;
}
