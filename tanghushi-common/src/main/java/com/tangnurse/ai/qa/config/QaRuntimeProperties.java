package com.tangnurse.ai.qa.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 问答运行期配置：检索、重排、上下文、缓存、反馈、回答生成。
 * 与 QaProperties 共用 tangnurse.ai.qa 前缀，各绑定自己的叶子节点。
 */
@ConfigurationProperties(prefix = "tangnurse.ai.qa")
public class QaRuntimeProperties {

    private Retrieval retrieval = new Retrieval();
    private Rerank rerank = new Rerank();
    private Context context = new Context();
    private Cache cache = new Cache();
    private Feedback feedback = new Feedback();
    private Answer answer = new Answer();
    private Es es = new Es();
    private Rabbit rabbit = new Rabbit();

    public Retrieval getRetrieval() {
        return retrieval;
    }

    public void setRetrieval(Retrieval retrieval) {
        this.retrieval = retrieval;
    }

    public Rerank getRerank() {
        return rerank;
    }

    public void setRerank(Rerank rerank) {
        this.rerank = rerank;
    }

    public Context getContext() {
        return context;
    }

    public void setContext(Context context) {
        this.context = context;
    }

    public Cache getCache() {
        return cache;
    }

    public void setCache(Cache cache) {
        this.cache = cache;
    }

    public Feedback getFeedback() {
        return feedback;
    }

    public void setFeedback(Feedback feedback) {
        this.feedback = feedback;
    }

    public Answer getAnswer() {
        return answer;
    }

    public void setAnswer(Answer answer) {
        this.answer = answer;
    }

    public Es getEs() {
        return es;
    }

    public void setEs(Es es) {
        this.es = es;
    }

    public Rabbit getRabbit() {
        return rabbit;
    }

    public void setRabbit(Rabbit rabbit) {
        this.rabbit = rabbit;
    }

    public static class Retrieval {
        private String mode = "memory";
        private int topK = 8;
        private int rrfK = 60;

        public String getMode() {
            return mode;
        }

        public void setMode(String mode) {
            this.mode = mode;
        }

        public int getTopK() {
            return topK;
        }

        public void setTopK(int topK) {
            this.topK = topK;
        }

        public int getRrfK() {
            return rrfK;
        }

        public void setRrfK(int rrfK) {
            this.rrfK = rrfK;
        }
    }

    public static class Rerank {
        private boolean enabled = false;
        private String model = "gte-rerank-v2";
        private int topN = 8;
        private long timeoutMs = 2500L;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public int getTopN() {
            return topN;
        }

        public void setTopN(int topN) {
            this.topN = topN;
        }

        public long getTimeoutMs() {
            return timeoutMs;
        }

        public void setTimeoutMs(long timeoutMs) {
            this.timeoutMs = timeoutMs;
        }
    }

    public static class Context {
        private String mode = "memory";
        private int ttlMinutes = 30;
        private int maxTurns = 3;

        public String getMode() {
            return mode;
        }

        public void setMode(String mode) {
            this.mode = mode;
        }

        public int getTtlMinutes() {
            return ttlMinutes;
        }

        public void setTtlMinutes(int ttlMinutes) {
            this.ttlMinutes = ttlMinutes;
        }

        public int getMaxTurns() {
            return maxTurns;
        }

        public void setMaxTurns(int maxTurns) {
            this.maxTurns = maxTurns;
        }
    }

    public static class Cache {
        private String mode = "memory";
        private int freqThreshold = 2;
        private int ttlMinutes = 120;

        public String getMode() {
            return mode;
        }

        public void setMode(String mode) {
            this.mode = mode;
        }

        public int getFreqThreshold() {
            return freqThreshold;
        }

        public void setFreqThreshold(int freqThreshold) {
            this.freqThreshold = freqThreshold;
        }

        public int getTtlMinutes() {
            return ttlMinutes;
        }

        public void setTtlMinutes(int ttlMinutes) {
            this.ttlMinutes = ttlMinutes;
        }
    }

    public static class Feedback {
        private String mode = "memory";

        public String getMode() {
            return mode;
        }

        public void setMode(String mode) {
            this.mode = mode;
        }
    }

    public static class Answer {
        private String mode = "auto";

        public String getMode() {
            return mode;
        }

        public void setMode(String mode) {
            this.mode = mode;
        }
    }

    /** ES 混合检索（BM25 + dense_vector kNN + RRF） */
    public static class Es {
        private String url = "http://localhost:9200";
        private String index = "slow_disease_kb";
        private String username = "";
        private String password = "";
        private long timeoutMs = 3000L;
        private boolean bootstrap = true;
        private String mapping = "es/slow_disease_kb-mapping-standard.json";
        private int knnK = 20;
        private int numCandidates = 100;
        private int candidateMultiplier = 3;
        private double vectorWeight = 0.50;
        private double minScore = 0.25;
        private double scoreFloorRatio = 0.55;
        private Embedding embedding = new Embedding();

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        public String getIndex() {
            return index;
        }

        public void setIndex(String index) {
            this.index = index;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public long getTimeoutMs() {
            return timeoutMs;
        }

        public void setTimeoutMs(long timeoutMs) {
            this.timeoutMs = timeoutMs;
        }

        public boolean isBootstrap() {
            return bootstrap;
        }

        public void setBootstrap(boolean bootstrap) {
            this.bootstrap = bootstrap;
        }

        public String getMapping() {
            return mapping;
        }

        public void setMapping(String mapping) {
            this.mapping = mapping;
        }

        public int getKnnK() {
            return knnK;
        }

        public void setKnnK(int knnK) {
            this.knnK = knnK;
        }

        public int getNumCandidates() {
            return numCandidates;
        }

        public void setNumCandidates(int numCandidates) {
            this.numCandidates = numCandidates;
        }

        public int getCandidateMultiplier() {
            return candidateMultiplier;
        }

        public void setCandidateMultiplier(int candidateMultiplier) {
            this.candidateMultiplier = candidateMultiplier;
        }

        public double getVectorWeight() {
            return vectorWeight;
        }

        public void setVectorWeight(double vectorWeight) {
            this.vectorWeight = vectorWeight;
        }

        public double getMinScore() {
            return minScore;
        }

        public void setMinScore(double minScore) {
            this.minScore = minScore;
        }

        public double getScoreFloorRatio() {
            return scoreFloorRatio;
        }

        public void setScoreFloorRatio(double scoreFloorRatio) {
            this.scoreFloorRatio = scoreFloorRatio;
        }

        public Embedding getEmbedding() {
            return embedding;
        }

        public void setEmbedding(Embedding embedding) {
            this.embedding = embedding;
        }

        /** mode = auto | dashscope | hash | none */
        public static class Embedding {
            private String mode = "auto";
            private String model = "text-embedding-v4";
            private int dimension = 1024;
            private long timeoutMs = 4000L;

            public String getMode() {
                return mode;
            }

            public void setMode(String mode) {
                this.mode = mode;
            }

            public String getModel() {
                return model;
            }

            public void setModel(String model) {
                this.model = model;
            }

            public int getDimension() {
                return dimension;
            }

            public void setDimension(int dimension) {
                this.dimension = dimension;
            }

            public long getTimeoutMs() {
                return timeoutMs;
            }

            public void setTimeoutMs(long timeoutMs) {
                this.timeoutMs = timeoutMs;
            }
        }
    }

    public static class Rabbit {
        private String exchange = "qa.exchange";
        private String routingKeyPrefix = "qa.feedback.";

        public String getExchange() {
            return exchange;
        }

        public void setExchange(String exchange) {
            this.exchange = exchange;
        }

        public String getRoutingKeyPrefix() {
            return routingKeyPrefix;
        }

        public void setRoutingKeyPrefix(String routingKeyPrefix) {
            this.routingKeyPrefix = routingKeyPrefix;
        }
    }
}
