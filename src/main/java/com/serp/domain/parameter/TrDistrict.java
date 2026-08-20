package com.serp.domain.parameter;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. TrProvince - bir ile bagli ilce (~973 satir toplam, V14 migration). */
@Entity
@Table(name = "tr_districts")
@Getter
@Setter
@NoArgsConstructor
public class TrDistrict {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "province_id", nullable = false)
    private Long provinceId;

    @Column(name = "name", nullable = false, length = 50)
    private String name;
}
