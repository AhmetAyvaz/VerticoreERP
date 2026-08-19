package com.serp.engine;

import com.serp.domain.accounting.PostingRule;
import java.util.List;

public record ResolvedPosting(PostingRule rule, List<ResolvedPostingLine> lines) {}
