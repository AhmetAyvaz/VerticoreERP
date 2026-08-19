package com.serp.engine;

import com.serp.domain.accounting.PostingSide;
import java.math.BigDecimal;

public record ResolvedPostingLine(String accountCode, PostingSide side, BigDecimal amount) {}
