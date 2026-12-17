package com.smarttimetable.student.service;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Curriculum knowledge base that produces up to 200+ verified, non-repeating
 * factual questions across 10 core CS/engineering domains as well as any custom topic.
 * Each sub-concept stores verified orthogonal facts so distractors are sampled strictly
 * from other real concepts (preventing ambiguous or fake options).
 */
final class QuizKnowledgeBase {

    record ConceptFact(
            String concept,
            String definition,
            String mechanism,
            String benefit,
            String pitfallOrFailure,
            String scenarioAction,
            String tradeOffComparison,
            String verificationCheck
    ) {}

    record SynthesizedItem(
            String stem,
            String[] options,
            int correctIndex,
            String concept,
            String explanation,
            String difficulty
    ) {}

    private QuizKnowledgeBase() {}

    static List<SynthesizedItem> generateDomainCurriculumQuestions(String topic, String difficulty) {
        List<ConceptFact> concepts = selectDomainConcepts(topic);
        if (concepts.isEmpty()) {
            return Collections.emptyList();
        }
        return expandConceptMatrix(topic, concepts, difficulty);
    }

    static List<SynthesizedItem> generateUniversalCurriculumQuestions(String topic, String difficulty) {
        String cleanTopic = (topic == null || topic.isBlank()) ? "Software Systems" : topic.trim();
        List<ConceptFact> concepts = buildUniversalEngineeringConcepts(cleanTopic);
        return expandConceptMatrix(cleanTopic, concepts, difficulty);
    }

    private static List<SynthesizedItem> expandConceptMatrix(
            String topic,
            List<ConceptFact> concepts,
            String difficulty) {

        List<SynthesizedItem> out = new ArrayList<>();
        int n = concepts.size();
        if (n < 4) return out;

        boolean isMixed = "Mixed".equalsIgnoreCase(difficulty);
        boolean allowEasy = isMixed || "Easy".equalsIgnoreCase(difficulty);
        boolean allowMedium = isMixed || "Medium".equalsIgnoreCase(difficulty);
        boolean allowHard = isMixed || "Hard".equalsIgnoreCase(difficulty);

        // Angle 0 (Easy): Concept Identification from Definition
        if (allowEasy) {
            for (int i = 0; i < n; i++) {
                ConceptFact f = concepts.get(i);
                int[] d = pickDistinctDistractors(i + 1, i, n);
                out.add(new SynthesizedItem(
                        "In " + topic + ", which concept or component matches this description: \"" + f.definition() + "\"?",
                        new String[]{f.concept(), concepts.get(d[0]).concept(), concepts.get(d[1]).concept(), concepts.get(d[2]).concept()},
                        0, f.concept(), f.concept() + ": " + f.definition(), "Easy"));
            }
            // Angle 1 (Easy): Primary Definition Lookup
            for (int i = 0; i < n; i++) {
                ConceptFact f = concepts.get(i);
                int[] d = pickDistinctDistractors(i + 1, i, n);
                out.add(new SynthesizedItem(
                        "Which statement accurately defines \"" + f.concept() + "\" in the context of " + topic + "?",
                        new String[]{f.definition(), concepts.get(d[0]).definition(), concepts.get(d[1]).definition(), concepts.get(d[2]).definition()},
                        0, f.concept(), f.concept() + " is defined as: " + f.definition(), "Easy"));
            }
            // Angle 2 (Easy): Core Engineering Benefit
            for (int i = 0; i < n; i++) {
                ConceptFact f = concepts.get(i);
                int[] d = pickDistinctDistractors(i + 2, i, n);
                out.add(new SynthesizedItem(
                        "What primary engineering advantage does \"" + f.concept() + "\" deliver in " + topic + "?",
                        new String[]{f.benefit(), concepts.get(d[0]).benefit(), concepts.get(d[1]).benefit(), concepts.get(d[2]).benefit()},
                        0, f.concept(), f.benefit(), "Easy"));
            }
        }

        // Angle 3, 4, 5 (Medium): Underlying Mechanism, Practical Scenario Selection, Comparison/Trade-off
        if (allowMedium || isMixed) {
            for (int i = 0; i < n; i++) {
                ConceptFact f = concepts.get(i);
                int[] d = pickDistinctDistractors(i + 3, i, n);
                out.add(new SynthesizedItem(
                        "How does \"" + f.concept() + "\" operate internally within " + topic + "?",
                        new String[]{f.mechanism(), concepts.get(d[0]).mechanism(), concepts.get(d[1]).mechanism(), concepts.get(d[2]).mechanism()},
                        0, f.concept(), f.mechanism(), "Medium"));
            }
            for (int i = 0; i < n; i++) {
                ConceptFact f = concepts.get(i);
                int[] d = pickDistinctDistractors(i + 4, i, n);
                out.add(new SynthesizedItem(
                        "When implementing \"" + f.concept() + "\" in a practical " + topic + " workflow, which action is MOST effective?",
                        new String[]{f.scenarioAction(), concepts.get(d[0]).scenarioAction(), concepts.get(d[1]).scenarioAction(), concepts.get(d[2]).scenarioAction()},
                        0, f.concept(), f.scenarioAction(), "Medium"));
            }
            for (int i = 0; i < n; i++) {
                ConceptFact f = concepts.get(i);
                int[] d = pickDistinctDistractors(i + 5, i, n);
                out.add(new SynthesizedItem(
                        "Which architectural comparison or trade-off accurately describes \"" + f.concept() + "\" in " + topic + "?",
                        new String[]{f.tradeOffComparison(), concepts.get(d[0]).tradeOffComparison(), concepts.get(d[1]).tradeOffComparison(), concepts.get(d[2]).tradeOffComparison()},
                        0, f.concept(), f.tradeOffComparison(), "Medium"));
            }
            // Extra cross-concept mapping at Medium when single Medium target needs >75 questions
            if (!isMixed) {
                for (int i = 0; i < n; i++) {
                    ConceptFact f = concepts.get(i);
                    int[] d = pickDistinctDistractors(i + 8, i, n);
                    out.add(new SynthesizedItem(
                            "A team studying " + topic + " needs this exact capability: \"" + f.benefit() + "\". Which mechanism should they apply?",
                            new String[]{f.concept(), concepts.get(d[0]).concept(), concepts.get(d[1]).concept(), concepts.get(d[2]).concept()},
                            0, f.concept(), f.concept() + " achieves this by: " + f.mechanism(), "Medium"));
                }
                for (int i = 0; i < n; i++) {
                    ConceptFact f = concepts.get(i);
                    int[] d = pickDistinctDistractors(i + 6, i, n);
                    out.add(new SynthesizedItem(
                            "Which diagnostic check confirms that \"" + f.concept() + "\" is functioning properly in " + topic + "?",
                            new String[]{f.verificationCheck(), concepts.get(d[0]).verificationCheck(), concepts.get(d[1]).verificationCheck(), concepts.get(d[2]).verificationCheck()},
                            0, f.concept(), f.verificationCheck(), "Medium"));
                }
                for (int i = 0; i < n; i++) {
                    ConceptFact f = concepts.get(i);
                    int[] d = pickDistinctDistractors(i + 7, i, n);
                    out.add(new SynthesizedItem(
                            "In " + topic + ", what operational risk arises if \"" + f.concept() + "\" is misconfigured or omitted?",
                            new String[]{f.pitfallOrFailure(), concepts.get(d[0]).pitfallOrFailure(), concepts.get(d[1]).pitfallOrFailure(), concepts.get(d[2]).pitfallOrFailure()},
                            0, f.concept(), f.pitfallOrFailure(), "Medium"));
                }
            }
        }

        // Angle 6, 7, 8 (Hard): Failure Mode Analysis, Rigorous Verification, Subtle Constraint Trade-offs
        if (allowHard) {
            for (int i = 0; i < n; i++) {
                ConceptFact f = concepts.get(i);
                int[] d = pickDistinctDistractors(i + 6, i, n);
                out.add(new SynthesizedItem(
                        "Under heavy production load or edge conditions in " + topic + ", what failure pattern specifically threatens \"" + f.concept() + "\"?",
                        new String[]{f.pitfallOrFailure(), concepts.get(d[0]).pitfallOrFailure(), concepts.get(d[1]).pitfallOrFailure(), concepts.get(d[2]).pitfallOrFailure()},
                        0, f.concept(), f.pitfallOrFailure(), "Hard"));
            }
            for (int i = 0; i < n; i++) {
                ConceptFact f = concepts.get(i);
                int[] d = pickDistinctDistractors(i + 7, i, n);
                out.add(new SynthesizedItem(
                        "Which rigorous verification or audit check validates invariants for \"" + f.concept() + "\" in " + topic + "?",
                        new String[]{f.verificationCheck(), concepts.get(d[0]).verificationCheck(), concepts.get(d[1]).verificationCheck(), concepts.get(d[2]).verificationCheck()},
                        0, f.concept(), f.verificationCheck(), "Hard"));
            }
            for (int i = 0; i < n; i++) {
                ConceptFact f = concepts.get(i);
                int[] d = pickDistinctDistractors(i + 9, i, n);
                out.add(new SynthesizedItem(
                        "Root-cause debugging in " + topic + " reveals this exact symptom: \"" + f.pitfallOrFailure() + "\". Which component's design rules were violated?",
                        new String[]{f.concept(), concepts.get(d[0]).concept(), concepts.get(d[1]).concept(), concepts.get(d[2]).concept()},
                        0, f.concept(), f.concept() + ": " + f.pitfallOrFailure(), "Hard"));
            }
            for (int i = 0; i < n; i++) {
                ConceptFact f = concepts.get(i);
                int[] d = pickDistinctDistractors(i + 5, i, n);
                out.add(new SynthesizedItem(
                        "Evaluating high-scale architecture decisions in " + topic + ": why would senior engineers prioritize \"" + f.concept() + "\"?",
                        new String[]{f.tradeOffComparison(), concepts.get(d[0]).tradeOffComparison(), concepts.get(d[1]).tradeOffComparison(), concepts.get(d[2]).tradeOffComparison()},
                        0, f.concept(), f.tradeOffComparison(), "Hard"));
            }
        }

        return out;
    }

    private static int[] pickDistinctDistractors(int seedStart, int excludeIdx, int total) {
        int[] res = new int[3];
        int filled = 0;
        int step = Math.max(1, total / 4);
        int cursor = Math.floorMod(seedStart, total);
        int guard = 0;
        while (filled < 3 && guard < total * 3) {
            if (cursor != excludeIdx) {
                boolean already = false;
                for (int j = 0; j < filled; j++) {
                    if (res[j] == cursor) {
                        already = true;
                        break;
                    }
                }
                if (!already) {
                    res[filled++] = cursor;
                }
            }
            cursor = (cursor + step) % total;
            if (filled < 3 && cursor == Math.floorMod(seedStart, total)) {
                cursor = (cursor + 1) % total;
            }
            guard++;
        }
        return res;
    }

    private static boolean matchesTopicWord(String text, String... keywords) {
        if (text == null || text.isBlank()) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        for (String kw : keywords) {
            if (kw.contains(" ")) {
                if (lower.contains(kw)) return true;
            } else if (Pattern.compile("\\b" + Pattern.quote(kw) + "\\b").matcher(lower).find()) {
                return true;
            }
        }
        return false;
    }

    private static List<ConceptFact> selectDomainConcepts(String topic) {
        if (matchesTopicWord(topic, "cloud computing", "cloud", "cc", "aws", "azure", "gcp", "docker", "kubernetes", "virtualization", "serverless")) {
            return cloudComputingConcepts();
        }
        if (matchesTopicWord(topic, "operating system", "operating systems", "os", "deadlock", "deadlocks", "scheduling", "paging", "virtual memory", "semaphore")) {
            return operatingSystemsConcepts();
        }
        if (matchesTopicWord(topic, "dbms", "sql", "database", "databases", "normalization", "rdbms", "acid")) {
            return dbmsConcepts();
        }
        if (matchesTopicWord(topic, "data structure", "data structures", "dsa", "linked list", "tree", "trees", "stack", "queue", "algorithm", "algorithms", "sorting", "graph", "graphs", "heap")) {
            return dsaConcepts();
        }
        if (matchesTopicWord(topic, "java", "oop", "oops", "spring", "spring boot", "jvm", "hibernate", "collections")) {
            return javaConcepts();
        }
        if (matchesTopicWord(topic, "computer network", "computer networks", "cn", "networking", "tcp", "udp", "ip", "routing", "http", "dns", "osi")) {
            return computerNetworksConcepts();
        }
        if (matchesTopicWord(topic, "full stack", "fsd", "web development", "react", "javascript", "node", "rest", "html", "css", "frontend", "backend")) {
            return fullStackConcepts();
        }
        if (matchesTopicWord(topic, "ai", "ml", "machine learning", "deep learning", "aiml", "neural", "nlp", "data science")) {
            return aiMlConcepts();
        }
        if (matchesTopicWord(topic, "software engineering", "se", "sdlc", "agile", "scrum", "testing", "devops", "ci/cd")) {
            return softwareEngConcepts();
        }
        if (matchesTopicWord(topic, "probability", "statistics", "ps", "ps-t", "discrete math", "discrete mathematics", "dm", "bayes")) {
            return probabilityConcepts();
        }
        return Collections.emptyList();
    }

    private static List<ConceptFact> cloudComputingConcepts() {
        return List.of(
                new ConceptFact("IaaS (Infrastructure as a Service)",
                        "On-demand virtualized compute; storage; and networking where the customer manages OS and applications",
                        "Hypervisors carve physical servers into elastic VMs; virtual disks; and private VPCs",
                        "Grants full operating system and runtime control without buying physical hardware",
                        "Unpatched guest OS kernels leave vulnerabilities open inside customer VMs",
                        "Provision multi-AZ VMs inside private subnets with automated OS security patching",
                        "More administrative overhead than PaaS in exchange for granular OS and kernel flexibility",
                        "Audit instance AMI patch levels and attached security group port rules"),
                new ConceptFact("PaaS (Platform as a Service)",
                        "Managed application runtime platform handling OS patching; scaling; and web servers automatically",
                        "Abstracts host VMs so developers push source artifacts directly to managed buildpacks",
                        "Accelerates feature shipping by removing OS maintenance and middleware setup",
                        "Vendor runtime constraints limit custom kernel modules or low-level network tuning",
                        "Deploy stateless web APIs to managed PaaS environments with automated health checks",
                        "Trades OS-level customization for faster developer velocity and managed scaling",
                        "Verify runtime engine version pinning and zero-downtime deploy rollback behavior"),
                new ConceptFact("SaaS (Software as a Service)",
                        "Ready-to-use multi-tenant software delivered over HTTPS and managed end-to-end by the vendor",
                        "Tenant isolation; data partitioning; and upgrades run transparently inside vendor cloud clusters",
                        "Zero installation or infrastructure upkeep for organizational end users",
                        "Poor tenant access governance or missing SSO leaves stale employee accounts exposed",
                        "Enforce SAML/OIDC Single Sign-On and role-based access policies per department",
                        "Eliminates maintenance burden while relinquishing infrastructure control and custom runtime choices",
                        "Review tenant audit logs; SSO enforcement; and third-party OAuth scopes"),
                new ConceptFact("Serverless FaaS (Function as a Service)",
                        "Event-driven short-lived execution model billing per invocation and millisecond of compute",
                        "Cloud schedulers spin up ephemeral micro-containers on triggers and tear them down when idle",
                        "Eliminates idle server cost completely for bursty or sporadic event workloads",
                        "Cold-start sandbox initialization spikes p99 latency on latency-critical synchronous paths",
                        "Keep functions lean; externalize state; and configure provisioned concurrency for hot paths",
                        "Beats always-on containers for spiky traffic while long steady CPU workloads cost more per hour",
                        "Monitor cold-start duration histograms; timeout thresholds; and dead-letter queues"),
                new ConceptFact("Type-1 Bare-Metal Hypervisor",
                        "Virtualization layer installed directly onto host hardware to schedule isolated guest VMs",
                        "Uses CPU hardware extensions (VT-x/AMD-V) to intercept privileged guest instructions and slice RAM/NICs",
                        "Enforces strong hardware-boundary isolation across distinct guest operating systems",
                        "Running heavy full guest OSes per instance incurs higher boot latency and RAM overhead",
                        "Pin NUMA nodes cleanly and enable virtio paravirtualized drivers for disk/network throughput",
                        "Stronger kernel-level boundary isolation than OS containers at higher memory footprint",
                        "Track CPU steal time (%st); hypervisor ballooning; and VM live-migration metrics"),
                new ConceptFact("OS-Level Containers (Docker)",
                        "Lightweight packaged application units isolating user-space dependencies over a shared host kernel",
                        "Leverages immutable union filesystem layers built via multi-stage Dockerfiles",
                        "Seconds-fast startup; identical dev-to-prod parity; and high compute density per host",
                        "Running processes as container root or bloated unpatched base images widens blast radius",
                        "Use distroless/slim non-root images paired with multi-stage builds and vulnerability scans",
                        "Much lighter and faster to boot than full VMs while sharing one host OS kernel",
                        "Run image CVE scans; non-root UID checks; and container health probes"),
                new ConceptFact("Linux Namespaces & Cgroups",
                        "Kernel primitives governing container process visibility isolation and hardware resource quotas",
                        "Namespaces scope PID/network/mount views while cgroups enforce CPU/RAM/I-O ceilings",
                        "Prevents one noisy neighbor container from starving peer services on shared nodes",
                        "Omitting memory limits lets a single leaky process trigger node-wide OOM kills",
                        "Configure explicit CPU requests and memory hard limits on every deployed container",
                        "Lightweight kernel isolation without nested VM emulation overhead",
                        "Inspect cgroup memory.oom_control events and CPU throttling ratios"),
                new ConceptFact("Kubernetes Pods & Readiness Probes",
                        "Smallest deployable K8s compute unit paired with automated traffic-readiness verification",
                        "Kubelet polls HTTP/TCP probes to control whether Service Endpoints route live requests to a pod",
                        "Shields users from hitting containers still warming caches or initializing DB pools",
                        "Confusing aggressive liveness kills with readiness delays triggers cascading restart storms",
                        "Use Readiness probes for traffic gating and conservative Liveness probes solely for wedged deadlocks",
                        "Adds orchestration complexity relative to single VMs in exchange for self-healing rollouts",
                        "Verify zero 502/503 drops during rolling pod replacement under sustained traffic"),
                new ConceptFact("Horizontal vs Vertical Auto-Scaling",
                        "Dynamic capacity adjustment either by adding replica instances (Horizontal) or resizing machine specs (Vertical)",
                        "Auto-scalers watch CPU; request queue depth; or custom SLO metrics to add/drain nodes",
                        "Sustains traffic surges gracefully while scaling back down to avoid idle cloud spend",
                        "In-memory local session state breaks user requests when horizontal instances scale out or drain",
                        "Store user sessions externally in Redis/DB before enabling Horizontal Auto-Scaling groups",
                        "Horizontal scaling avoids single-node hardware ceilings whereas Vertical suits legacy single-node DBs",
                        "Test scale-out warmup speed and graceful connection draining during scale-in events"),
                new ConceptFact("Application Load Balancer (L7)",
                        "Layer-7 reverse proxy distributing HTTP/HTTPS traffic across healthy backend targets",
                        "Terminates TLS and inspects URI paths; host headers; and cookies for intelligent routing",
                        "Prevents single backend failures from taking down the entire web entry point",
                        "Misconfigured idle timeouts or sticky-session pins create skewed hot spots on one backend",
                        "Enable cross-zone balancing; health-check thresholds; and HTTP-to-HTTPS redirects",
                        "Inspects HTTP routes more flexibly than L4 balancers at marginally higher CPU per packet",
                        "Validate backend target deregistration drain time during simulated instance termination"),
                new ConceptFact("Cloud Object Storage (S3/Blob)",
                        "Flat HTTP-accessible storage built for immutable blobs; backups; and media with extreme durability",
                        "Replicates checksummed immutable objects automatically across multiple facilities in a region",
                        "Practically unlimited elastic capacity billed strictly per stored GB without sizing disks",
                        "Storing public-read ACLs accidentally exposes sensitive organizational documents globally",
                        "Enforce Block Public Access; bucket encryption (KMS); versioning; and lifecycle tiering rules",
                        "Higher per-object API latency than block NVMe SSDs while offering 11-nines durability",
                        "Audit IAM bucket policies; public-access blocks; and lifecycle archival transitions"),
                new ConceptFact("Content Delivery Network (CDN)",
                        "Globally distributed edge cache nodes serving static and cacheable dynamic responses near users",
                        "Resolves requests via Anycast DNS to the closest PoP edge server before hitting origin servers",
                        "Cuts end-user round-trip time drastically while shielding origin servers from traffic floods",
                        "Missing Cache-Control headers or unbounded cache keys leak personalized private responses",
                        "Separate static hashed asset paths with long TTLs from private no-store API JSON responses",
                        "Dramatically reduces origin egress bandwidth at the cost of cache invalidation complexity",
                        "Inspect X-Cache HIT/MISS headers and Origin Shield egress reduction metrics"),
                new ConceptFact("Virtual Private Cloud (VPC) Subnets",
                        "Isolated logical virtual network topology separating public DMZ tiers from private backend tiers",
                        "Route tables and Internet/NAT gateways govern whether subnets receive public ingress or outbound access",
                        "Protects databases and internal microservices from direct public internet scans",
                        "Placing production relational databases inside public subnets exposes ports to automated attacks",
                        "Keep databases and worker tiers inside private subnets behind an ALB in public subnets",
                        "Adds routing/NAT design setup while cutting lateral network exposure dramatically",
                        "Verify VPC route tables so private DB subnets hold zero route to Internet Gateways"),
                new ConceptFact("IAM Principle of Least Privilege",
                        "Security discipline granting identities strictly the minimal actions and resources needed",
                        "Evaluates explicit Deny over Allow policies tied to short-lived scoped IAM roles",
                        "Limits credential compromise blast radius strictly to narrow permissions",
                        "Attaching wildcard AdministratorAccess or embedding static root keys inside code causes breaches",
                        "Use short-lived federated IAM instance roles rather than long-lived access keys in config files",
                        "Requires upfront policy granularity compared to broad role shortcuts while safeguarding data",
                        "Run IAM Access Analyzer to prune unused permissions and verify MFA on privileged logins"),
                new ConceptFact("Shared Responsibility Model",
                        "Cloud governance contract dividing security 'OF the cloud' (vendor) vs 'IN the cloud' (customer)",
                        "Vendor patches physical racks and hypervisors; customer secures IAM; network rules; and encryption",
                        "Clarifies exact ownership of compliance; patching; and data-protection tasks across service tiers",
                        "Assuming cloud providers back up or secure misconfigured customer databases leads to data loss",
                        "Document explicit customer patching; key rotation; and backup tests per IaaS/PaaS/SaaS service",
                        "Customer security obligation shrinks as service model shifts from IaaS toward PaaS and SaaS",
                        "Review quarterly compliance matrices mapping every threat vector to vendor vs customer controls"),
                new ConceptFact("Multi-AZ Replication vs Point-in-Time Backups",
                        "Synchronous cross-datacenter failover pairing compared against scheduled snapshot recovery",
                        "Multi-AZ mirrors writes across separate power/cooling zones; backups persist WAL snapshots to object stores",
                        "Delivers automated failover in seconds with near-zero RPO when one datacenter loses power",
                        "Replicating accidental DROP TABLE commands immediately across Multi-AZ means snapshots remain essential",
                        "Combine Multi-AZ high availability for outages with immutable backups for logical corruption",
                        "Multi-AZ eliminates downtime RPO/RTO whereas snapshots protect against human/ransomware deletion",
                        "Execute automated periodic backup restore drills into isolated staging environments"),
                new ConceptFact("CAP Theorem Trade-Off",
                        "Distributed systems law stating partition-tolerant stores trade strict Consistency vs full Availability",
                        "During a network split between nodes; systems either reject minority writes (CP) or serve divergent data (AP)",
                        "Prevents designers from making contradictory SLA promises under real datacenter partitions",
                        "Assuming zero network partitions inside cloud systems causes split-brain corruption on transient links",
                        "Choose CP stores for financial/inventory ledgers and AP caches where eventual sync suffices",
                        "Balances strict single-copy linearizability against continuous read/write uptime across failures",
                        "Run Chaos partition injection tests between availability zones to verify chosen CP/AP behavior"),
                new ConceptFact("Circuit Breaker & Exponential Backoff",
                        "Resilience patterns stopping retry storms from overwhelming degraded downstream cloud APIs",
                        "Opens circuits after repeated failure thresholds and spaces retries out with randomized jitter",
                        "Lets struggling services recover rapidly instead of collapsing under synchronized retry floods",
                        "Tight zero-delay retry loops multiply traffic 10x right when a downstream service is overloaded",
                        "Always pair bounded exponential backoff with random jitter and fast fallback states",
                        "Slightly increases fast-fail error visibility temporarily in exchange for preventing cascade outages",
                        "Simulate downstream 503 latency spikes in load tests and confirm bounded retry rates"),
                new ConceptFact("Blue-Green & Canary Deployments",
                        "Progressive release pipelines routing production traffic safely between old and new application versions",
                        "Canaries shift small traffic percentages first; Blue-Green swaps load balancer target groups cleanly",
                        "Captures live regressions immediately with instant zero-downtime rollback",
                        "Incompatible non-backward-compatible DB schema drops break instant rollback to Blue instances",
                        "Apply expand-and-contract additive DB migrations before switching Blue-Green routing",
                        "Increases parallel compute cost briefly during cutover to gain near-zero rollout risk",
                        "Compare canary vs baseline error rates and p95 latency before automating full 100% promotion"),
                new ConceptFact("Infrastructure as Code (IaC)",
                        "Declarative version-controlled provisioning templates managing cloud topology reliably",
                        "Diffs desired state files against live API state to apply idempotent infrastructure plans",
                        "Eliminates manual console drift and lets teams recreate identical staging/prod stacks swiftly",
                        "Editing live consoles manually out-of-band creates state drift that overwrites config later",
                        "Store Terraform/CloudFormation state remotely with locking and peer-review plan diffs in CI",
                        "Adds upfront template discipline while eliminating brittle manual ClickOps server setup",
                        "Run automated drift detection plans and static security policy checks (tfsec/Checkov) pre-merge")
        );
    }

    private static List<ConceptFact> operatingSystemsConcepts() {
        return List.of(
                new ConceptFact("Process Control Block (PCB)", "Kernel structure holding a process's PID; registers; program counter; memory maps; and open files", "Kernel swaps PCBs inside memory on every timer interrupt or blocking I/O syscall", "Lets OS pause and resume any process transparently at arbitrary instruction boundaries", "Failing to clean PCB slots after child exit leaves Zombie entries filling the process table", "Parent processes must reap exited children cleanly using wait()/waitpid() handlers", "Larger metadata footprint per process compared to lighter user-level thread structs", "Check process tables for orphaned 'Z' state zombies during stress runs"),
                new ConceptFact("Context Switching", "Mechanism saving CPU registers and stack pointer of one task and restoring another's", "Kernel saves state into the outgoing PCB; updates page table base (CR3); and restores next registers", "Enables fair interactive time-sharing multitasking across single and multi-core CPUs", "Excessively short scheduling slices spend more CPU cycles saving/loading state than useful work", "Tune time quantum sizes much larger than hardware context-switch latency (~microseconds)", "Switching threads inside one address space avoids costly TLB flushes needed by full processes", "Profile voluntary vs involuntary context-switch counters under peak thread counts"),
                new ConceptFact("FCFS CPU Scheduling", "Non-preemptive FIFO dispatcher running processes strictly in arrival timestamp order", "Queues ready tasks sequentially and executes each until completion or blocking I/O", "Simple zero-overhead dispatcher completely immune to process starvation", "Convoy effect causes short interactive jobs to stall behind one long CPU-bound batch task", "Pair preemptive schedulers rather than FCFS for latency-sensitive interactive systems", "Minimal scheduling complexity versus higher average waiting time for varied burst lengths", "Verify worst-case waiting time variance when long batch jobs precede quick interactive ones"),
                new ConceptFact("Round Robin Time-Sharing", "Preemptive scheduler allocating fixed circular time quanta evenly among ready processes", "Hardware timer interrupts trigger rotation to the tail of the ready queue upon quantum expiry", "Guarantees bounded interactive response time across all active runnable processes", "Tuning quantum q too tiny degrades throughput via continuous context switches; too large mimics FCFS", "Choose quantum q so ~80% of CPU bursts finish inside a single slice cleanly", "Balances responsiveness fairly while trading higher total turnaround than pure SJF", "Measure p95 interactive response time alongside context-switch overhead ratio"),
                new ConceptFact("Shortest Job First & Starvation", "Greedy dispatcher prioritizing tasks with minimal predicted next CPU burst duration", "Schedules shortest estimated bursts first; minimizing mathematically optimal average wait time", "Minimizes average wait time across mixed CPU burst distributions", "A steady arrival stream of short tasks starves long-running jobs indefinitely", "Apply Aging gradually boosting priority of tasks waiting long inside ready queues", "Theoretical optimal average wait time requires burst-length estimation and aging safeguards", "Test starvation scenarios confirming low-priority aging boosts guarantee eventual dispatch"),
                new ConceptFact("Coffman Deadlock Conditions", "Four simultaneous conditions (Mutual Exclusion; Hold & Wait; No Preemption; Circular Wait) required for deadlock", "Processes form cyclic resource-wait dependency chains where nobody releases held locks", "Provides exact structural levers so breaking any single condition prevents deadlocks outright", "Acquiring shared locks in inconsistent reverse orders across threads introduces subtle cyclic deadlocks", "Enforce a strict global lock-acquisition hierarchy across every subsystem", "Lock ordering avoids heavy runtime rollback detection without disabling concurrency", "Run static lock-order inversion checks and multi-thread stress tests consistently"),
                new ConceptFact("Banker's Deadlock Avoidance", "Dynamic safety check granting resource allocations only if a safe finish sequence still exists", "Maintains Allocation; Max; Available; and Need matrices to simulate grant safety pre-commit", "Prevents deadlocks without blocking independent safe concurrent workloads", "Requires processes to declare maximum resource bounds upfront and incurs O(m * n^2) check cost", "Use Banker's when fixed bounded resource claims are known statically upfront", "Higher runtime checking cost than static lock ordering while allowing flexible allocation order", "Verify safety-sequence solver rejects transitions entering unsafe zero-margin states"),
                new ConceptFact("Demand Paging & Page Faults", "Virtual memory policy loading disk-backed 4KB pages into physical RAM frames lazily only when referenced", "Invalid page-table entry triggers a hardware trap into the OS to fetch a free frame and update PTE", "Allows programs larger than physical RAM to start swiftly without loading dead code pages", "Sudden page-fault bursts degrade execution orders of magnitude down to disk seek speeds", "Prefetch sequential pages cleanly and avoid random sparse scans over cold swap data", "Cuts upfront load latency and RAM waste versus eager loading at fault-trap overhead", "Monitor major vs minor page-fault rates per process during cold vs warm workloads"),
                new ConceptFact("Virtual Memory Thrashing", "Pathological overload where processes spend more time swapping pages than executing CPU instructions", "Aggregate active working-set pages exceed physical RAM frames; causing continuous mutual eviction", "Working-set monitoring exposes exact memory pressure before throughput collapses completely", "Adding more processes into a thrashing scheduler worsens global fault storms instead of raising CPU usage", "Suspend lower-priority processes dynamically to restore working-set headroom in RAM", "Admission throttling drops concurrency count cleanly to restore near-100% productive CPU utilization", "Alert when disk swap activity spikes simultaneously alongside plummeting CPU utilization"),
                new ConceptFact("Translation Lookaside Buffer (TLB)", "High-speed associative CPU hardware cache accelerating virtual-to-physical page number lookups", "Caches recent page-table entries on-chip so instruction fetches bypass multi-level RAM page walks", "Avoids 4x–5x memory latency penalties per virtual address dereference on 64-bit kernels", "Frequent address-space switches without ASID tagging flush TLB entries and trigger miss bursts", "Leverage hugepages (2MB/1GB) for large buffers to stretch TLB reach cleanly", "Fast small hardware SRAM cache trading capacity limits for single-cycle translation speed", "Check TLB shootdown IPI counts and cache-miss counters under memory-intensive jobs"),
                new ConceptFact("Belady's Anomaly & Stack Algorithms", "Surprising defect where FIFO page replacement can generate MORE page faults with MORE physical RAM frames", "FIFO ignores recency of reference; failing the subset inclusion property satisfied by LRU/Optimal", "Demonstrates why true LRU/Clock algorithms consistently outperform pure FIFO replacement", "Assuming extra RAM always fixes FIFO fault rates fails on non-stack eviction policies", "Deploy Clock (Second-Chance) or LRU approximations rather than naive FIFO frame eviction", "Minimal hardware metadata in FIFO versus monotonic fault reduction guarantees in stack algorithms", "Verify fault counts across increasing frame limits [3..6] on reference access traces"),
                new ConceptFact("Copy-on-Write (CoW) POSIX fork()", "Memory optimization sharing read-only parent physical frames across child processes until mutation occurs", "Marks shared PTEs read-only and intercepts write faults to clone strictly the single dirtied page", "Makes spawning large server processes via fork()+exec() nearly instantaneous with minimal RAM copy", "Heavy parent write mutations immediately after fork() trigger widespread CoW page-fault storms", "Call exec() immediately after fork() or use posix_spawn() cleanly to keep CoW overhead tiny", "Orders-of-magnitude faster spawn and memory savings over eager deep address-space duplication", "Measure child spawn latency and post-fork minor page faults on large-heap parents"),
                new ConceptFact("Mutex vs Counting Semaphore", "Synchronization primitives differentiating strict single-owner locks vs multi-permit resource signaling", "Mutex checks releasing thread == owning thread; semaphores atomically increment/decrement permit counts", "Prevents accidental cross-thread unlocks on mutexes while letting semaphores coordinate pools cleanly", "Priority inversion occurs when low-priority threads hold mutexes required by high-priority callers", "Enable Priority Inheritance on real-time mutexes and keep critical sections brief", "Ownership guarantees on mutexes guard invariants whereas semaphores bridge producer-consumer queues", "Run lock-ownership assertions and deadlock sanitizers during concurrent CI test passes"),
                new ConceptFact("Internal vs External Fragmentation", "Memory waste inside fixed block boundaries (Internal) vs scattered tiny free gaps between variable blocks (External)", "Fixed paging leaves trailing unused bytes in final pages; variable partitioning fragments contiguous heap", "Guides allocator choice (Buddy/Slab + Paging) for predictable long-running memory stability", "External fragmentation rejects large contiguous allocations even when total free bytes look ample", "Use Paging hardware mapping non-contiguous frames virtually plus slab pools for fixed kernel objects", "Fixed frames eliminate external fragmentation entirely at tiny internal page-tail waste", "Track slab utilization ratios and buddy-allocator contiguous free block histograms"),
                new ConceptFact("POSIX Threads vs Processes", "Execution units sharing one address space/heap/open FDs vs fully isolated independent address spaces", "Threads reuse parent memory mappings and switch fast; processes isolate crashes cleanly behind MMU boundaries", "Lightweight shared-memory communication and ultra-fast context switching across threads", "Unsynchronized data races or one segfault inside a shared thread crashes every sibling thread in that process", "Protect shared thread state with mutexes/atomics cleanly or isolate untrusted plugins in processes", "Trades crash-isolation safety for fast memory sharing and low-overhead thread switching", "Run ThreadSanitizer (TSan) to detect unsynchronized data races reliably"),
                new ConceptFact("System Calls & Dual-Mode Protection", "Hardware privilege transition (User Ring 3 -> Kernel Ring 0) gating sensitive disk/network/MMU actions", "SYSCALL/TRAP switches stack to kernel mode and validates user pointers rigorously before kernel access", "Stops buggy or malicious user applications from overwriting OS memory or device registers directly", "High-frequency tiny write() syscalls incur significant mode-switch overhead per byte", "Buffer small I/O payloads in user space before issuing batched read/write syscalls", "Software trap boundary enforces strict OS safety at minor register-switch latency", "Verify syscall arguments strictly validate user-space pointer bounds to avoid kernel bugs")
        );
    }

    private static List<ConceptFact> dbmsConcepts() {
        return List.of(
                new ConceptFact("Primary Key Constraint", "Minimal candidate key uniquely identifying every tuple in a relation with NOT NULL enforced", "Builds a backing unique B+Tree/hash index rejecting NULL and duplicate row keys", "Guarantees entity integrity and fast exact-row lookup performance", "Using mutable natural fields like email/phone as primary keys forces cascading key updates", "Prefer immutable surrogate keys alongside UNIQUE constraints on business fields", "Enforces strict row uniqueness versus nullable non-unique secondary indexes", "Inspect primary key indexes and verify zero NULL/duplicate violations exist"),
                new ConceptFact("Foreign Key & Referential Integrity", "Relational constraint linking child tuple references strictly to valid existing parent primary keys", "Validates INSERT/UPDATE references against parent index and applies ON DELETE policies cleanly", "Prevents dangling orphan records across normalized multi-table schemas", "Disabling foreign key checks during bulk imports leaves corrupted orphan child rows silently", "Pair foreign keys with backing child indexes to keep parent deletes fast", "Maintains strict cross-table consistency versus application-only soft references", "Run orphan-check LEFT JOIN queries verifying every child reference resolves cleanly"),
                new ConceptFact("ACID Atomicity & WAL", "All-or-nothing transaction guarantee backed sequentially by Write-Ahead Logging", "Records before/after images into sequential WAL before committing so crashes undo/redo cleanly", "Protects multi-step updates (like bank transfers) from half-written state on power loss", "Skipping transactions across paired mutations leaves balances inconsistent on mid-way errors", "Wrap multi-table updates in single explicit transactions with sequential WAL fsync", "Sequential WAL commits run far faster than synchronous random heap page flushes", "Simulate crash recovery replay tests confirming uncommitted transactions roll back cleanly"),
                new ConceptFact("Isolation Levels & Phantoms", "Concurrency boundaries trading lock/MVCC isolation strength against transaction throughput", "Controls whether transactions encounter dirty reads; non-repeatable reads; or phantom range inserts", "Lets teams pick safe isolation boundaries (Read Committed / Repeatable Read / Serializable) per query", "READ COMMITTED still suffers lost updates on naive read-modify-write balance increments without locking", "Use atomic UPDATE ... WHERE increments or SELECT FOR UPDATE on read-modify-write rows", "Higher SERIALIZABLE safety prevents all anomalies while increasing conflict aborts/locks", "Test concurrent transaction interleavings for phantom inserts and lost-update anomalies"),
                new ConceptFact("Second Normal Form (2NF)", "Normalization stage eliminating partial dependencies where attributes depend on part of a composite key", "Decomposes partial-key attributes into separate tables keyed strictly by their true determinant", "Removes duplicate storage and update anomalies across junction relationships", "Leaving student_name inside a (student_id, course_id) enrollment table breaks 2NF", "Split entity attributes cleanly into Student, Course, and Enrollment tables", "Reduces redundant duplication at the cost of explicit JOIN reconstruction on reads", "Audit every composite-key table verifying non-key fields depend on the FULL primary key"),
                new ConceptFact("Third Normal Form (3NF) & BCNF", "Normalization tiers removing transitive dependencies (3NF) and requiring every determinant be a superkey (BCNF)", "Extracts non-key -> non-key chains into independent lookup tables referencing clean keys", "Stops update/deletion anomalies when shared lookup metadata changes in one location", "Over-normalizing hot analytics dashboards causes excessive multi-way JOIN latency", "Normalize operational OLTP tables to 3NF/BCNF and selectively denormalize read-only summaries", "BCNF eliminates all FD redundancy even on prime attributes where 3NF leaves rare edge overlap", "Check functional dependencies verifying zero non-superkey determinants remain"),
                new ConceptFact("B+Tree Indexes & Leftmost Prefix", "Balanced multi-way disk-friendly tree storing sorted keys and sibling-linked leaf ranges", "Searches logarithmic tree height O(log_B N) and navigates left-to-right across leaf pointers for ranges", "Accelerates selective equality predicates; BETWEEN ranges; and pre-sorted ORDER BY queries", "Indexing every column on write-heavy OLTP tables triggers massive write amplification and index bloat", "Design composite indexes matching exact leading WHERE equality columns followed by range columns", "Speeds selective reads drastically while adding synchronous index maintenance cost on every write", "Run EXPLAIN/ANALYZE confirming index seeks instead of sequential full-table scans"),
                new ConceptFact("Parameterized PreparedStatements", "SQL execution mechanism compiling query grammar first and transmitting user inputs strictly as bound data", "Separates AST SQL parsing from typed bind-value buffers inside the DB protocol", "Eliminates classic tautology/UNION SQL Injection vulnerabilities completely", "Concatenating user strings directly inside SQL queries allows arbitrary attacker query rewriting", "Reject raw string SQL concatenation everywhere; bind every variable parameter cleanly", "Also boosts server plan caching alongside 100% SQL injection defense", "Audit codebase ensuring zero string-concatenated variables enter JDBC/SQL statements"),
                new ConceptFact("WHERE vs HAVING Execution Order", "SQL filtering separation between pre-aggregation tuple filtering (WHERE) and post-GROUP BY filtering (HAVING)", "Engine scans FROM/JOIN -> filters tuples via WHERE -> groups via GROUP BY -> filters groups via HAVING", "Prunes irrelevant rows early before costly grouping buffers and hash aggregates allocate", "Filtering unaggregated columns in HAVING forces full grouping of millions of discarded rows first", "Place individual-row predicates in WHERE and keep only aggregate predicates (COUNT/SUM) in HAVING", "Early WHERE pruning dramatically shrinks aggregate memory footprint", "Verify EXPLAIN plans confirm row predicates push down prior to aggregate steps"),
                new ConceptFact("Strict Two-Phase Locking (Strict 2PL)", "Locking protocol requiring transactions to hold exclusive write locks continuously until commit or abort", "Separates growing lock acquisition phase from commit-time release to block dirty reads", "Guarantees conflict-serializable schedules completely immune to cascading rollback chains", "Long-held interactive transactions across user think-time stall peer transactions waiting on locks", "Keep transactions concise and release idle connections before calling external slow HTTP APIs", "Prevents cascading aborts compared to basic 2PL while risking deadlocks needing wait-graph detection", "Monitor lock-wait durations and deadlock frequency counters in database metrics"),
                new ConceptFact("MVCC (Multi-Version Concurrency Control)", "Concurrency architecture keeping timestamped tuple versions so readers never block writers", "Snapshots read consistent committed versions matching transaction start ID while writers append new rows", "Allows non-blocking consistent SELECT snapshots simultaneously alongside concurrent OLTP writes", "Long-running idle read transactions prevent vacuuming obsolete tuple versions, causing table bloat", "Configure statement/idle-in-transaction timeouts and run routine autovacuum/compaction", "Drastically lowers read-write lock contention compared to pessimistic read locks", "Monitor dead-tuple bloat ratios and oldest active snapshot transaction ages"),
                new ConceptFact("INNER vs LEFT OUTER JOIN", "Relational set matching distinguishing matched pairs only (INNER) vs preserving unmatched left rows (LEFT)", "Joins probe hashed or indexed right keys and emit NULL placeholders when LEFT rows lack matches", "Retains full entity rosters cleanly even when optional child counts/records are empty", "Adding WHERE right_col = 'X' silently converts a LEFT JOIN back into an INNER JOIN", "Filter optional right-table conditions inside the ON clause rather than WHERE for LEFT JOINs", "LEFT JOIN protects zero-match parent records whereas INNER JOIN filters strictly paired rows", "Test JOIN outputs explicitly using parent records that have zero matching child tuples"),
                new ConceptFact("TRUNCATE vs DELETE vs DROP", "SQL removal operations differing in transaction granularity; schema preservation; and storage deallocation", "DELETE scans/logs rows individually; TRUNCATE deallocates table data pages rapidly; DROP destroys schema", "TRUNCATE resets massive staging tables orders of magnitude faster than row-by-row DELETE", "Using TRUNCATE without caution bypasses row-level triggers and can lock referenced foreign keys", "Use DELETE WHERE for targeted business cleanup; TRUNCATE for staging resets; avoid accidental DROP", "Trades row-level trigger firing and fine filters for instantaneous bulk page reclamation", "Confirm staging cleanup scripts verify environment flags before issuing DDL TRUNCATE/DROP"),
                new ConceptFact("Covering Index & Index-Only Scan", "Index storing all columns needed by a SELECT query inside leaf pages without fetching heap rows", "Executor answers SELECT directly from B+Tree leaf entries; skipping random disk heap lookups", "Delivers large read speedups on wide tables by cutting random heap I/O cleanly", "Adding excessive INCLUDE columns bloats index cache size and slows write maintenance", "Include strictly narrow hot query columns for critical read-heavy endpoints", "Avoids extra table heap fetches at modest index size growth", "Check EXPLAIN plans verifying Heap Fetches stay zero during Index-Only Scans"),
                new ConceptFact("Hash Join vs Nested Loop Join", "Physical join algorithms suited for large unsorted tables (Hash) vs small indexed tables (Nested Loop)", "Hash Join builds an in-memory hash table on the smaller input; Nested Loop probes inner index per outer row", "Optimal physical join selection cuts multi-million-row analytical query times cleanly", "Outdated table statistics mislead the optimizer into Nested-Loop scanning massive unindexed tables", "Keep table histograms/ANALYZE statistics fresh after large bulk data loads", "Nested Loop excels on tiny selective batches whereas Hash Join wins on large equi-joins", "Review EXPLAIN row estimates vs actual row counts to spot stale optimizer statistics"),
                new ConceptFact("Sharding vs Read Replicas", "Horizontal write partitioning across nodes (Sharding) vs scaling read-heavy SELECT traffic (Replicas)", "Read replicas replay WAL asynchronously from primary; Shards route keys via hash/range across primaries", "Scales read QPS cleanly with replicas before taking on distributed cross-shard transaction complexity", "Poor sharding keys skew 90% of writes onto a single hot shard or break cross-shard joins", "Scale reads via replicas and caching first; partition strictly with uniform high-cardinality keys", "Replicas risk slight replication lag whereas Sharding multiplies cross-node operational complexity", "Track replica lag milliseconds and per-shard storage/QPS skew metrics")
        );
    }

    private static List<ConceptFact> dsaConcepts() {
        return List.of(
                new ConceptFact("Stack (LIFO)", "Linear structure permitting insertions (push) and removals (pop) strictly at one top end", "Tracks top index/head pointer with O(1) push/pop/peek operations", "Models call stacks; expression parsing; balanced brackets; and DFS state naturally", "Calling pop/peek on an empty stack causes underflow crashes without size guards", "Check isEmpty() before every pop/peek operation in parsers and monotonic stack sweeps", "Strict top-only access in exchange for deterministic O(1) nested unwinding", "Verify balanced-parentheses and empty-stack edge cases cleanly"),
                new ConceptFact("Queue & Circular Buffer (FIFO)", "Linear structure enqueuing at the rear and dequeuing from the front in arrival order", "Modular wrap-around `(tail + 1) % cap` avoids O(n) front-array shifting cleanly", "Preserves strict arrival fairness across BFS levels and producer-consumer tasks", "Using plain array shift(0) degrades queue throughput to O(n) per dequeue under load", "Implement queues using circular ring buffers or linked tail/head pointers", "Circular arrays maximize CPU cache locality compared to pointer-heavy linked queues", "Verify wrap-around boundary transitions when ring buffers fill and drain repeatedly"),
                new ConceptFact("Singly Linked List & Pointer Wiring", "Dynamic sequence of nodes where each node points forward to the next element in heap", "Prepending rewires node.next = head; head = node in strict O(1) constant time", "Supports O(1) head/tail splices without copying contiguous blocks on resize", "Rewriting links in the wrong order leaks tail references and breaks traversal chains", "Save next references before updating pointers; prefer dummy sentinel head nodes", "Trades O(n) random access and poor cache locality for O(1) splice flexibility", "Verify 0-node; 1-node; and 2-node head/tail boundary mutations cleanly"),
                new ConceptFact("Floyd's Cycle & Entry Detection", "Two-pointer (tortoise & hare) algorithm finding linked-list cycles in O(n) time and O(1) extra space", "Fast pointer advances 2 steps while slow advances 1 until meeting; resetting slow to head locates entry", "Eliminates O(n) HashSet overhead completely when detecting loops", "Forgetting null checks on fast or fast.next triggers NullPointerExceptions on acyclic lists", "Guard `while (fast != null && fast.next != null)` carefully before advancing", "O(1) auxiliary space vs O(n) visited set at slightly trickier pointer invariant", "Test empty; single-node self-loop; and normal cyclic tail cases thoroughly"),
                new ConceptFact("Binary Search & Monotonic Invariants", "Divide-and-conquer search halving sorted monotonic intervals in O(log n) worst-case steps", "Computes `mid = lo + (hi - lo) / 2` and discards the impossible half cleanly", "Scales logarithmically even across billions of sorted items in under ~32 steps", "Writing `(lo + hi) / 2` overflows signed 32-bit ints; off-by-one loops hang infinitely", "Compute overflow-safe midpoints and maintain strict half-open [lo, hi) invariants cleanly", "Requires O(n log n) pre-sorting upfront whereas linear scans require O(1) setup on tiny lists", "Check 0-element; 1-element; 2-element; and duplicate boundary first/last matches"),
                new ConceptFact("Quicksort vs Introsort", "Partition-based in-place sort averaging O(n log n) backed by Heapsort fallback in Introsort", "Selects pivots carefully and switches to Heapsort if recursion depth exceeds 2*log(n)", "Fastest practical in-memory sort due to sequential cache-friendly partitioning", "Naive first-element pivot choice degrades to O(n^2) on already-sorted or reverse-sorted arrays", "Use randomized/median-of-three pivots or Introsort hybrid fallbacks in libraries", "In-place cache locality beats Merge Sort while sacrificing natural stability", "Benchmark reverse-sorted; all-equal; and organ-pipe adversarial test inputs"),
                new ConceptFact("Merge Sort Stability", "Divide-and-conquer sort splitting slices in halves and merging sorted runs in guaranteed O(n log n)", "Merges elements keeping equal left-half items ahead of right-half items (`<=` comparison)", "Guarantees strict O(n log n) worst-case latency and preserves equal-key relative order", "Requires O(n) auxiliary merge buffers unlike strictly in-place Heapsort", "Prefer Merge Sort for linked lists (O(1) extra pointer space) and external disk sorting", "Stable deterministic O(n log n) runtime versus O(n) extra RAM for contiguous arrays", "Confirm duplicate-key secondary order remains intact after multi-pass sorts"),
                new ConceptFact("AVL Tree Double Rotations (LR/RL)", "Self-balancing BST maintaining height difference `|h(L) - h(R)| <= 1` via single/double rotations", "Zig-zag Left-Right imbalance performs Left rotation on child followed by Right rotation on ancestor", "Guarantees O(log n) worst-case search; insert; and delete heights", "Performing a single outer rotation on a zig-zag LR shape fails to restore BST height balance", "Detect exact balance-factor signs on both ancestor and child before rotating", "Stricter height balance gives slightly faster lookups than Red-Black trees at more delete rotations", "Verify inorder sequence remains strictly sorted after every LL/RR/LR/RL rotation"),
                new ConceptFact("Binary Min-Heap & Heapify", "Nearly complete binary tree stored in an array where every parent <= both children", "Extracts min in O(log n) via swap-with-last + sift-down; bottom-up buildHeap runs in O(n) time", "Powers priority queues; Dijkstra; event schedulers; and Top-K streaming cleanly", "Assuming heap arrays are globally sorted (only parent->child order holds, not siblings)", "Use Floyd's bottom-up O(n) heapify rather than N individual O(log n) insertions", "O(1) peek-min without balanced BST pointer overhead, while arbitrary searches take O(n)", "Test extract-min and sift-up/sift-down when parent ties children or heap hits size 1"),
                new ConceptFact("Open-Addressing Hash Tables & Tombstones", "Collision-resolution storing keys directly inside probe slots using deleted tombstone markers", "Lookup continues probing past deleted tombstone markers and stops solely on genuinely empty slots", "Eliminates pointer chasing per bucket entry and keeps small hash keys cache-resident", "Clearing deleted slots to NULL breaks probe chains for keys inserted earlier past that slot", "Rehash proactively when load factor exceeds ~0.7 or tombstones accumulate heavily", "Better cache locality at low load factors than Separate Chaining while degrading near full load", "Test insert -> delete -> lookup-later-colliding-key sequences to verify probe continuity"),
                new ConceptFact("Breadth-First Search (BFS)", "Level-by-level graph traversal backed by a FIFO queue discovering vertices at increasing hop counts", "Marks nodes visited upon ENQUEUE (not dequeue) to prevent exponential duplicate queuing", "Discovers minimum-hop shortest paths reliably in unweighted graphs in O(V + E)", "Marking visited only upon dequeue enqueues shared neighbors multiple times redundantly", "Mark visited immediately when pushing into the FIFO queue", "BFS finds minimum-edge distances while DFS suits backtracking/topological structure", "Verify disconnected components and cyclic graphs terminate without infinite loops"),
                new ConceptFact("DFS Back-Edges & Kahn's Cycle Detection", "Directed graph traversals distinguishing valid DAG topological orderings from cyclic dependencies", "Kahn queues zero-indegree nodes; cycles occur iff emitted count < |V|; DFS catches recursion-stack back-edges", "Essential for dependency resolvers; build graphs; and cycle detection in O(V + E)", "Reusing a single global visited flag without an active recursion-stack flag mislabels cross-edges as cycles", "Use 3-color states (Unvisited / Visiting / Visited) in DFS or Kahn's BFS queue cleanly", "Kahn's iterative queue avoids deep-graph stack overflows cleanly compared to recursive DFS", "Verify both diamond DAG cross-edges and true self/multi-node cycles cleanly"),
                new ConceptFact("Dijkstra vs Bellman-Ford Shortest Paths", "Single-source weighted shortest paths comparing greedy min-heap relaxation vs full V-1 passes", "Dijkstra settles closest unvisited node permanently; Bellman-Ford relaxes every edge V-1 times", "Dijkstra achieves fast O((V + E) log V) performance on non-negative routing weights", "Negative-weight edges break Dijkstra's greedy assumption that settled nodes never improve later", "Verify zero negative edges before picking Dijkstra; run Bellman-Ford to detect negative cycles", "Trades general negative-weight support for dramatic speedups via greedy heap extraction", "Skip stale heap entries `if (d > dist[u]) continue;` to prevent degraded priority loops"),
                new ConceptFact("Dynamic Programming & Overlapping Subproblems", "Optimization solving overlapping recursive subproblems once via bottom-up tables or top-down memoization", "Caches subproblem answers keyed by state variables cleanly to avoid exponential recomputation", "Turns exponential O(2^n) recursion into polynomial O(n^2) or O(n * W) runtime", "Missing base cases or updating 1D rolling arrays in forward order double-counts items in 0/1 Knapsack", "Ensure topological dependency order (iterate weights backward for 0/1 Knapsack)", "Trades extra table memory (often reducible to 1D row) to avoid exponential redundant calls", "Compare memoized/DP output against brute-force small inputs cleanly"),
                new ConceptFact("Two-Stacks FIFO Queue Amortization", "Simulating FIFO queue semantics cleanly with two LIFO stacks in amortized O(1) per operation", "Pushes arrivals to inbox stack and transfers inbox into outbox strictly when outbox becomes empty", "Each item is pushed and popped across stacks boundedly (<= 4 times total)", "Pouring inbox into outbox on EVERY dequeue breaks O(1) amortization to O(n) worst-case", "Refill outbox strictly inside `if (outbox.isEmpty())` blocks", "Provides constant amortized throughput without linked pointers", "Trace mixed push/pop sequences verifying outbox refill happens solely when empty"),
                new ConceptFact("Disjoint Set Union (Union-Find) & Path Compression", "Tracks connected component partitions near-O(α(N)) using union-by-rank and path compression", "Flattens tree paths lazily during find() while attaching smaller rank trees beneath larger ones", "Powers Kruskal's Minimum Spanning Tree and dynamic connectivity checks near-O(1)", "Merging blindly without rank/size balances degenerates paths to O(n) linked chains", "Pair path compression inside find() with union by rank/size strictly", "Massive speedups on connectivity queries without building adjacency lists continuously", "Assert `find(x) == find(y)` merges cleanly and stops redundant cycle edges")
        );
    }

    private static List<ConceptFact> javaConcepts() {
        return List.of(
                new ConceptFact("JVM & Platform-Independent Bytecode", "Runtime virtual machine compiling and executing `.class` bytecode cleanly across host OSes", "Interprets hot paths initially and JIT-compiles frequent loops directly to native machine CPU instructions", "Write-once run-anywhere portability combined with adaptive profile-guided native speed", "Benchmarking un-warmed cold loops measures interpretation overhead rather than steady JIT throughput", "Warm up microbenchmarks properly and match production heap flags (-Xmx)", "Adds modest startup warmup latency compared to AOT native binaries for high peak throughput", "Inspect GC logs and JIT compilation metrics under sustained server load"),
                new ConceptFact("equals() and hashCode() Contract", "Pair of Object methods defining logical value equivalence and hash bucket placement consistently", "Equal objects per equals() MUST yield identical integer hashCode() outputs; reverse isn't mandatory", "Prevents silent lost lookups inside HashMap; HashSet; and ConcurrentHashMap buckets", "Overriding equals() alone without hashCode() causes identical keys to miss inside HashMaps", "Generate paired equals/hashCode strictly on immutable business keys (never mutable Hibernate DB IDs)", "Constant-time O(1) average bucket lookup depends completely on stable consistent hashes", "Write unit checks testing identical object copies inside HashSet and as HashMap keys"),
                new ConceptFact("Spring @Transactional Self-Invocation Trap", "Proxy boundary rule explaining why internal `this.method()` calls bypass declarative AOP transactions", "Spring wraps beans in CGLIB/JDK dynamic proxies that intercept only calls arriving from outside callers", "Prevents surprising silent non-rollback commits or lazy-loading failures inside service classes", "Annotating a private method or calling an inner @Transactional method via `this` skips rollback safety", "Extract transactional boundaries cleanly into a separate injected Spring bean or keep entry methods public", "Proxy-based AOP keeps domain classes clean at the cost of requiring external boundary calls", "Verify rollback behavior explicitly in `@SpringBootTest` integration tests"),
                new ConceptFact("volatile & Java Memory Model (JMM)", "Field modifier enforcing cross-thread main-memory visibility and prohibiting instruction reordering around writes", "Establishes strict happens-before ordering between volatile write and subsequent volatile read across threads", "Solves stale CPU-cache flag visibility cleanly without blocking lock overhead", "Compound updates like `volatile count++` still lose increments under concurrent read-modify-write races", "Use AtomicInteger/LongAdder or synchronized blocks for multi-step compound updates; keep volatile for single flags", "Lighter visibility guarantee than full mutex locks when state transitions are atomic writes/reads", "Verify double-checked singletons declare instance references volatile cleanly"),
                new ConceptFact("String Immutability & StringBuilder", "Core Java design keeping String character arrays permanently immutable after construction", "Allows JVM string-pool deduplication; cached hashCode; and thread-safe Map keys without synchronization", "Prevents callers from silently mutating shared passwords; URLs; or HashMap keys downstream", "Concatenating Strings via `+` inside large loops allocates O(n^2) temporary arrays and GC churn", "Use StringBuilder cleanly inside iterative loops while keeping String for immutable domain values", "Guarantees security and hash stability at minor heap churn only if abused in tight loops", "Inspect hot loops ensuring StringBuilder/String.join replaces repeated `+` concatenation"),
                new ConceptFact("ArrayList vs LinkedList Performance", "List implementations backed by contiguous resizable arrays vs heap-scattered doubly linked nodes", "ArrayList resizes geometrically (1.5x) for O(1) indexed access; LinkedList allocates 2 pointers per node", "ArrayList dominates practically all real workloads thanks to CPU cache-line spatial locality", "Using LinkedList for indexed `for (int i=0; i<n; i++) list.get(i)` degrades iteration to O(n^2)", "Default to ArrayList (or ArrayDeque for queue/deque ends) unless specific splice semantics apply", "Contiguous memory efficiency beats theoretical O(1) mid-list splice almost everywhere", "Use enhanced for-each iterators and ArrayList/ArrayDeque cleanly in service collections"),
                new ConceptFact("ConcurrentHashMap Locking Mechanics", "Thread-safe high-concurrency Map supporting lock-free reads alongside localized per-bucket writes", "Uses volatile node reads without locks and CAS + per-bin synchronized locks solely on head collisions", "Scales reads effortlessly across dozens of cores where Collections.synchronizedMap bottlenecks", "Calling `if (!map.containsKey(k)) map.put(k, v)` externally is NOT atomic and races concurrently", "Replace compound check-then-act sequences with atomic `computeIfAbsent` or `putIfAbsent`", "Eliminates coarse whole-map lock contention compared to legacy Hashtable/synchronizedMap", "Verify computeIfAbsent lambdas avoid mutating other keys in the same map"),
                new ConceptFact("Spring IoC & Constructor Injection", "Inversion of Control container managing bean wiring and lifecycles through constructor dependencies", "Constructs beans with required non-null dependencies upfront rather than fragile field reflection", "Makes unit testing trivial without Spring context and guarantees immutable initialized dependencies", "Circular dependencies between two beans cause BeanCurrentlyInCreationException crashes on startup", "Prefer constructor injection and break dependency cycles cleanly by extracting shared domain helpers", "Strict constructor wiring catches missing mocks immediately at compile/test time", "Verify clean unit tests can instantiate services directly using plain `new Service(...)`"),
                new ConceptFact("Checked vs Unchecked Exceptions", "Java compile-time checked exception enforcement vs runtime unchecked error propagation", "Checked exceptions require explicit try/catch or throws declaration; RuntimeException propagates freely", "Forces explicit handling at recoverable I/O boundaries without cluttering internal business lambdas", "Catching `Exception e` silently inside empty blocks hides critical data corruption bugs completely", "Log actionable context and rethrow domain-specific exceptions rather than swallowing failures", "Balances explicit API failure contracts against clean stream/functional ergonomics", "Audit catch blocks ensuring zero empty catches or swallowed InterruptedExceptions"),
                new ConceptFact("try-with-resources & AutoCloseable", "Deterministic resource management closing streams/connections automatically upon scope exit", "Compiler generates try-finally close() blocks handling suppressed exceptions cleanly in reverse order", "Eliminates JDBC connection pool exhaustion and OS file-descriptor leaks under exceptions", "Opening streams outside try-with-resources leaks native handles permanently when lines throw mid-method", "Wrap every InputStream; BufferedReader; Connection; and PDDocument cleanly inside try(...)", "Concise reliable deterministic cleanup compared to manual nested null-checked finally blocks", "Confirm connection pool active count returns strictly to baseline after error paths"),
                new ConceptFact("JVM Metaspace & ClassLoader Leaks", "Native memory region holding loaded class metadata; proxies; and constant pools outside heap", "Dynamic CGLIB proxies and ClassLoaders remain live until their owning ClassLoader becomes unreachable", "Prevents static heap limits from constraining dynamically compiled class definitions cleanly", "Creating dynamic proxy factories or ThreadLocal leaks per hot reload exhausts Metaspace OOM", "Always call `ThreadLocal.remove()` cleanly in finally blocks and reuse shared proxy singletons", "Flexible native class metadata sizing requiring explicit MaxMetaspaceSize bounds in containers", "Monitor Metaspace committed MB over multi-hour soak runs checking for flat steady plateaus"),
                new ConceptFact("Java Streams & Lazy Terminal Operations", "Declarative collection pipelines executing intermediate filter/map stages lazily on terminal reduction", "Processes elements one-by-one fused down the pipeline rather than allocating extra intermediate lists", "Improves readability and fuses transformations without manual temporary loop collections", "Reusing a consumed Stream instance throws IllegalStateException; parallel streams block shared ForkJoinPool", "Keep parallelStream() off blocking I/O/DB calls and avoid shared mutable side effects inside map()", "Cleaner declarative data flow versus imperative index loops when transformations stay pure", "Verify stream pipelines remain pure and side-effect-free cleanly")
        );
    }

    private static List<ConceptFact> computerNetworksConcepts() {
        return List.of(
                new ConceptFact("OSI Layer 3 (Network Routing & IP)", "Layer managing logical IP addressing; fragmentation; and multi-hop packet forwarding across subnets", "Routers inspect destination IP headers against longest-prefix routing tables to pick next hops", "Connects distinct LAN technologies cleanly across global internet backbones", "Asymmetric or stale routing tables create forwarding loops dropped via TTL exhaustion", "Use aggregated CIDR prefixes cleanly to shrink core BGP routing table size", "Logical end-to-end addressing vs Layer-2 link-local MAC switching", "Trace paths via traceroute/mtr verifying TTL decrement and loop-free hops"),
                new ConceptFact("TCP Three-Way Handshake", "Connection setup sequence (SYN -> SYN-ACK -> ACK) synchronizing initial sequence numbers in both directions", "Prevents delayed duplicate packets from older connections from corrupting new byte streams", "Establishes verified bidirectional state and MSS/window parameters cleanly", "Half-open SYN floods exhaust server SYN backlog queues unless SYN cookies are enabled", "Enable kernel SYN cookies and tune listen backlogs under high connection arrival bursts", "Adds 1 RTT setup latency before first payload byte unless using TLS 1.3 / QUIC 0-RTT", "Capture SYN/SYN-ACK/ACK exchange validating zero packet retransmission loops"),
                new ConceptFact("TCP Congestion Control & Fast Recovery", "Adaptive window scaling (Slow Start; AIMD; Fast Retransmit) preventing network queue collapse", "3 duplicate ACKs cut cwnd in half cleanly via Fast Recovery; RTO timeouts reset cwnd to 1 MSS", "Maximizes shared link bandwidth fairly while backing off cleanly before buffers overflow", "Large bufferbloat queues delay packet drops cleanly and inflate round-trip latency drastically", "Tune Active Queue Management (FQ-CoDel/PIE) and modern congestion control (BBR/CUBIC)", "Avoids full slow-start resets on isolated single-packet losses via Fast Recovery", "Inspect cwnd sawtooth progression and duplicate-ACK counts during packet loss runs"),
                new ConceptFact("TCP TIME_WAIT (2*MSL)", "Closing socket state waiting twice Maximum Segment Lifetime after sending final FIN-ACK", "Drains stray in-flight packets from the old 4-tuple and allows retransmitting a lost final ACK", "Protects subsequent connections on the same ephemeral port from accepting stale data", "Opening tens of thousands of short-lived local sockets per second exhausts ephemeral port ranges", "Reuse persistent HTTP Keep-Alive connection pools instead of opening a TCP socket per request", "Guarantees clean stream boundary safety at temporary kernel TCB memory cost (~60s)", "Monitor netstat TIME_WAIT counts verifying HTTP/DB pooling keeps new-connection churn low"),
                new ConceptFact("UDP vs TCP Latency Trade-Off", "Unreliable connectionless datagram transport vs reliable byte-stream delivery", "UDP adds just an 8-byte header with zero handshakes; zero ACKs; and zero head-of-line stalling", "Ideal for DNS single-packet lookups and live audio/video streams favoring freshness over retries", "Unbounded UDP flooding without application pacing triggers severe congestion collapse across paths", "Implement application-level framing; sequence numbering; or QUIC congestion control over UDP", "Minimizes latency jitter whereas TCP prioritizes 100% lossless in-order delivery", "Measure packet jitter and loss thresholds cleanly for live UDP streaming tests"),
                new ConceptFact("HTTP/2 Multiplexing & Head-of-Line Blocking", "Binary framed HTTP protocol multiplexing concurrent streams cleanly over one shared TCP socket", "Interleaves tagged stream frames without waiting sequentially for prior HTTP responses to finish", "Eliminates multiple parallel TCP handshakes and slow-starts per page load", "A single dropped TCP packet still stalls ALL multiplexed HTTP/2 streams inside the OS kernel", "Adopt HTTP/3 (QUIC over UDP) when lossy mobile networks suffer TCP head-of-line stalls", "Cuts connection overhead sharply while sharing TCP loss vulnerability (solved in QUIC)", "Verify single-connection concurrent asset waterfall speed on simulated 1% loss"),
                new ConceptFact("ARP (Address Resolution Protocol)", "Local subnet discovery resolving an IPv4 next-hop address into its Layer-2 Ethernet MAC", "Broadcasts `Who has IP X?` across the LAN and caches the unicast MAC reply briefly", "Bridges logical IP routing seamlessly onto physical Ethernet switch frames", "Unsolicited forged ARP replies (ARP spoofing) hijack LAN traffic toward attacker hosts silently", "Enable Dynamic ARP Inspection (DAI) and DHCP snooping on managed access switches", "Fast subnet-local resolution without central directories, scoped strictly within one broadcast domain", "Inspect `arp -a` tables checking for unexpected duplicate MAC mappings across IPs"),
                new ConceptFact("DNS Hierarchical Resolution", "Distributed hierarchical naming system mapping domain names cleanly into IP and service records", "Traverses Root -> TLD -> Authoritative nameservers unless cached locally within TTL windows", "Decouples human hostnames from shifting backend server IPs seamlessly", "Excessively short DNS TTLs add lookup latency while excessively long TTLs stall IP failover updates", "Set balanced ~60s TTLs on failover endpoints alongside redundant geographically split NS hosts", "Scales globally via decentralized TTL caching rather than one single bottleneck directory", "Trace `dig +trace` outputs checking CNAME resolution depth and TTL expirations"),
                new ConceptFact("CIDR Subnetting & Longest Prefix Match", "Classless IP address allocation splitting variable network-prefix bits cleanly via `/prefix` masks", "Routers pick the forwarding route matching the MOST specific (longest) network bit prefix", "Prevents IPv4 address exhaustion and shrinks routing tables via contiguous route summarization", "Overlapping poorly planned VPC CIDR ranges prevent peering networks together later", "Plan non-overlapping CIDR blocks hierarchically across environments before provisioning VPCs", "Flexible right-sized subnets compared to legacy wasteful Class A/B/C boundaries", "Verify binary netmask host-range math `2^(32-prefix) - 2` cleanly"),
                new ConceptFact("RIP (Distance Vector) vs OSPF (Link State)", "Routing protocols sharing hop-count neighbor vectors (RIP) vs flooding full link topology (OSPF)", "OSPF floods Link-State Advertisements to run local Dijkstra SPF independently across every router", "OSPF converges cleanly in seconds without RIP's slow count-to-infinity routing loops", "Leaving flat un-area'd giant OSPF topologies forces frequent full SPF recalculations on link flaps", "Segment large enterprise backbones into OSPF Area 0 plus stub edge areas", "Trades slightly higher LSA memory for rapid loop-free enterprise convergence", "Verify count-to-infinity prevention mechanisms (split horizon/poison reverse) in RIP vs OSPF LSA"),
                new ConceptFact("NAPT (Port-Based NAT)", "Gateway translation rewriting private LAN source IP+port tuples onto shared public IPv4 ports", "Maintains stateful flow mapping tables routing external return packets back to exact LAN hosts", "Extends scarce public IPv4 space seamlessly across entire campuses and private subnets", "Direct inbound P2P connections fail behind symmetric NAT without STUN/TURN or port forwarding", "Place public inbound services behind explicit load balancers rather than direct NAT traversal", "Preserves IPv4 scarcity and hides internal topology while breaking strict end-to-end IP reachability", "Check NAT translation table exhaustion limits under bursty P2P/webhook workloads"),
                new ConceptFact("TLS 1.3 Encryption & Forward Secrecy", "Transport security authenticating endpoints via X.509 certs and encrypting sessions via ephemeral keys", "Uses ECDHE key exchange establishing fresh per-session shared secrets in 1 round-trip", "Compromising a server private key later cannot decrypt previously recorded network traffic (PFS)", "Using static RSA key exchanges or expired unvalidated certs exposes sessions to MitM replay", "Enforce TLS 1.2+/1.3 with AEAD ciphers (AES-GCM/ChaCha20) and automated cert renewal", "1-RTT faster handshake and stronger Perfect Forward Secrecy over legacy TLS 1.1/1.2 static RSA", "Test TLS endpoints ensuring weak RC4/SSLv3 ciphers are disabled cleanly")
        );
    }

    private static List<ConceptFact> fullStackConcepts() {
        return List.of(
                new ConceptFact("REST Idempotency (GET/PUT/DELETE vs POST)", "HTTP method contract guaranteeing repeated identical calls yield identical resource state", "PUT/DELETE act idempotently on exact resource URIs whereas POST creates new distinct records", "Lets client network retries run safely on timeouts without creating duplicate rows", "Implementing state-creating transfers on GET or unguarded POST triggers double billing on retries", "Add Idempotency-Key headers on payment/creation POST endpoints cleanly", "Supports safe client retries across flaky mobile networks without duplicate inserts", "Test firing duplicate PUT and Idempotency-Key POST requests confirming single creation"),
                new ConceptFact("CORS & Browser Same-Origin Policy", "Browser security rule blocking cross-origin JS responses unless target API opts in via headers", "Browsers send preflight OPTIONS checks validating Access-Control-Allow-Origin/Methods/Headers", "Stops malicious tabs from silently reading authenticated responses across bank/admin tabs", "Setting `Access-Control-Allow-Origin: *` alongside `Allow-Credentials: true` is rejected by browsers", "Whitelist explicit trusted frontend origins carefully when cookies/credentials are sent", "Protects end-user browser sessions strictly inside client runtimes (not server-to-server curl)", "Inspect preflight OPTIONS 200 headers confirming exact Origin match and no wildcard conflicts"),
                new ConceptFact("JWT Stateless Authentication", "Signed token claims (`header.payload.signature`) allowing servers to verify identity cleanly without DB lookups", "Verifies HMAC/RSA cryptographic signatures locally to trust encoded username and role claims", "Scales horizontally across stateless API servers effortlessly without sticky session stores", "Storing sensitive unencrypted secrets inside Base64 JWT payloads leaks them transparently to clients", "Keep JWTs small; short-lived; signed strongly; and never put passwords inside claims", "Note: JWTs cannot easily be revoked instantly before expiry without short TTLs or revocation lists", "Verify tampered JWT tokens fail with HTTP 401 cleanly before reaching protected controllers"),
                new ConceptFact("XSS vs HttpOnly Cookies & CSRF", "Browser defense balancing JS token visibility against automated cross-site cookie attachment", "HttpOnly shields cookies from `document.cookie` XSS theft; SameSite/CSRF tokens block forged cross-site POSTs", "Prevents single script-injection bugs from silently exfiltrating long-lived admin sessions", "Putting raw JWTs in localStorage lets any injected script read and ship the token offsite", "Escape/sanitize untrusted HTML cleanly (textContent over innerHTML) and enforce CSP headers", "Combines HttpOnly confidentiality with SameSite=Lax/CSRF protection cleanly", "Audit DOM insertions ensuring untrusted strings never enter raw HTML templates unescaped"),
                new ConceptFact("React Virtual DOM & Keys", "Lightweight JS UI tree diffing reconciler computing minimal DOM updates per state change", "Compares component snapshots cleanly and assigns stable identity `key` props across dynamic lists", "Prevents expensive whole-page browser layout thrashing during frequent state updates", "Using array index as list `key` corrupts input focus and checkbox states when sorting/deleting rows", "Assign stable unique database IDs as React `key` props on every mapped list item", "Minimal real DOM mutations keep interactive UI frames near 60 FPS", "Test inserting/reordering dynamic rows verifying component local state tracks exact item IDs"),
                new ConceptFact("React memo, useCallback & Re-render Cascades", "Optimization tools stabilizing prop identities so pure child subtrees skip redundant renders", "Memoizes shallow-compared components alongside stable callback references across parent renders", "Keeps massive tables and dashboard grids snappy during unrelated sibling typing/hover updates", "Passing fresh inline object literals/lambdas invalidates React.memo checks on every keystroke", "Stabilize expensive child callbacks with useCallback only around measured hot-path subtrees", "Avoids over-memoizing trivial elements where dependency arrays cost more than plain render", "Use React DevTools Profiler highlighting wasted renders cleanly on keystrokes"),
                new ConceptFact("Node.js Single-Threaded Event Loop", "Non-blocking async I/O loop multiplexing thousands of concurrent connections cleanly per process", "Delegates slow disk/network operations to OS kernel pools and fires callbacks when ready", "Handles massive concurrent I/O fan-out with tiny RAM overhead per open socket", "Running heavy CPU loops/sync fs reads on the main thread stalls EVERY connected user simultaneously", "Offload CPU-heavy compression/parsing to Worker Threads cleanly rather than blocking the loop", "Superior I/O concurrency throughput versus thread-per-connection blocking servers", "Monitor Event Loop lag histograms checking p99 tick delay stays under ~20ms"),
                new ConceptFact("Debounce vs Throttle Input Handling", "Rate-limiting patterns taming noisy UI bursts (debounce) vs periodic stream updates (throttle)", "Debounce resets timers on each event until idle; Throttle enforces at most 1 call per N milliseconds", "Eliminates redundant search API floods on fast typing and smooths expensive scroll handlers", "Omission fires dozens of out-of-order fetch calls where slower earlier responses overwrite newer results", "Combine input debouncing with AbortController request cancellation on stale queries", "Debounce waits for pause (autocomplete); Throttle delivers regular ticks (scroll/resize)", "Verify rapid typing of 10 chars emits just 1 final API search query"),
                new ConceptFact("N+1 ORM Query Bottleneck", "Database anti-pattern firing 1 query for N parents plus N individual lazy queries for children", "Unfetched JPA/Hibernate `@OneToMany` proxies issue extra SELECTs during JSON serialization", "Fixing N+1 cuts API response time from seconds down to single-digit milliseconds", "Enabling `spring.jpa.open-in-view` hides lazy queries silently inside HTTP threads", "Use `JOIN FETCH` queries or DTO projections loading required relations in 1 batched query", "Batched joins slash DB round-trips cleanly while needing pagination care on collection joins", "Count actual SQL query executions in test runs ensuring loops never scale O(N) queries"),
                new ConceptFact("Salted BCrypt Password Hashing", "Slow adaptive one-way cryptographic hashing resisting offline brute-force and rainbow tables", "Combines unique random per-user salts with tunable CPU-hard key-stretching work factors", "Ensures identical user passwords hash completely differently and defeat leaked DB cracking", "Using fast plain MD5/SHA-256 lets GPUs test billions of passwords per second", "Upgrade BCrypt work cost proportionally with hardware improvements (~10-12 rounds)", "Intentionally slow auth hashing protects stored hashes whereas fast SHA suits file checksums", "Verify raw password strings are never persisted unhashed or returned inside API DTOs"),
                new ConceptFact("Async Concurrency (Promise.all & Error Boundaries)", "Parallel coordination dispatching independent async fetches simultaneously cleanly", "Resolves aggregate promises concurrently in `max(latency)` time instead of sequential `sum(latency)`", "Cuts dashboard multi-API page load wait times dramatically", "Unchecked sequential awaits serialize unrelated calls needlessly while unhandled rejections crash tasks", "Use Promise.allSettled cleanly when partial panel success is preferable to total page failure", "Faster aggregate load time with careful error isolation via allSettled vs fail-fast Promise.all", "Simulate 1 failing API alongside 2 healthy APIs confirming graceful partial rendering"),
                new ConceptFact("Browser Cache-Control & Asset Fingerprinting", "HTTP caching pairing immutable content-hashed bundles (`index-abc123.js`) with non-cached entry HTML", "Content hashes change automatically whenever code edits so browsers serve fresh JS without stale bugs", "Gives instant zero-network local cache hits for static bundles across repeat page visits", "Serving mutable `/js/app.js` without version busting forces users onto broken stale code", "Serve `index.html` as `no-cache` and static hashed assets as `max-age=31536000, immutable`", "Maximizes repeat-visit speed without risking stale client code mismatches", "Verify DevTools Network reloads fetch fresh bundles cleanly right after new builds")
        );
    }

    private static List<ConceptFact> aiMlConcepts() {
        return List.of(
                new ConceptFact("Supervised vs Unsupervised Learning", "ML paradigms split by presence of ground-truth target labels (Supervised) vs unlabeled discovery", "Supervised minimizes target-label loss; Unsupervised discovers clusters/manifolds from raw features", "Solves both targeted prediction/classification and exploratory customer segmentation cleanly", "Evaluating unsupervised clusters strictly by arbitrary accuracy metrics without validation fails", "Align model choice cleanly to label availability and business decision framing", "Labeled supervision maximizes accuracy whereas clustering avoids expensive manual labeling", "Confirm unlabeled test targets stay unseen throughout model exploration"),
                new ConceptFact("Overfitting vs Underfitting (Bias-Variance)", "Generalization balance contrasting overly flexible noise memorization vs overly rigid under-capacity models", "High variance fits training noise tightly; High bias misses systematic true signal trends", "Guides regularization; depth limits; and data-collection strategy based on learning curves", "Evaluating solely on training data rewards overfit models that fail completely on unseen users", "Compare training vs validation learning curves cleanly to diagnose bias vs variance", "Balances model capacity flexibly against available training sample volume", "Check whether adding training data or raising regularization closes train-val accuracy gaps"),
                new ConceptFact("Precision; Recall; F1 & Imbalanced Datasets", "Evaluation metrics focusing strictly on minority-class correctness rather than raw accuracy", "Precision measures predicted-positive purity; Recall measures true-positive coverage; F1 takes harmonic mean", "Exposes true failure modes on 99:1 fraud; spam; or medical diagnosis imbalanced data", "Reporting 99% accuracy on a 1% positive class hides 0% real fraud detection cleanly", "Inspect Precision-Recall AUC and calibrate decision thresholds per business FP/FN cost", "Precision vs Recall tuning trades false alarms cleanly against missed detections", "Evaluate minority-class confusion matrices explicitly on stratified held-out test splits"),
                new ConceptFact("Cross-Validation & Data Leakage", "K-fold evaluation verifying robustness across rotated validation splits without leaking test statistics", "Fits scalers; imputers; and feature selection strictly inside each training fold before scoring", "Produces honest low-variance performance estimates across limited datasets", "Normalizing or oversampling (SMOTE) the entire dataset BEFORE splitting leaks test hints into training", "Wrap every preprocessing step inside an isolated Pipeline (`fit_transform` on train only)", "K-fold cuts single-split luck cleanly while multiplying training compute K times", "Audit preprocessing pipelines confirming zero test-set mean/variance enters training transforms"),
                new ConceptFact("Non-Linear Activation Functions (ReLU/GELU)", "Element-wise non-linear neural transformations allowing stacked layers to approximate arbitrary curves", "Zeros/gates negative activations cleanly (`max(0, x)`) while preserving non-saturated positive gradients", "Prevents multi-layer deep networks from collapsing algebraically into one linear matrix multiply", "Saturating Sigmoid/Tanh gates in deep nets squash gradients near zero during backpropagation", "Prefer ReLU/GELU activations inside hidden layers; reserve Softmax/Sigmoid strictly for final outputs", "ReLU fixes deep gradient vanishing cleanly while dying-ReLU variants (LeakyReLU/GELU) smooth negatives", "Inspect hidden-layer gradient norms and dead-neuron percentages during training epochs"),
                new ConceptFact("Residual Skip Connections (ResNet)", "Architectural shortcut adding layer inputs cleanly (`x + F(x)`) across blocks in deep neural nets", "Provides direct unimpeded identity gradient highways backward during deep backpropagation", "Enables training 50-1000+ layer networks cleanly without accuracy degradation", "Plain deep stacks lose signal/gradients exponentially past ~20 layers cleanly", "Insert residual identity shortcuts across convolutional and Transformer FFN blocks", "Minimal extra FLOPs in exchange for smooth deep gradient flow", "Confirm gradient norms stay bounded across early input layers in deep architectures"),
                new ConceptFact("Transformers & Self-Attention", "Sequence architecture modeling global pairwise token relationships directly in parallel without recurrence", "Computes `softmax(QK^T / sqrt(d_k))V` weighting contextual relevance across every position", "Eliminates RNN sequential bottlenecks and captures long-range document context cleanly", "Full self-attention scales O(N^2) in memory and compute with token sequence length N", "Scale embeddings with sinusoidal/RoPE positional encodings and FlashAttention/sliding windows", "Parallel O(1) path length vs RNN O(N) sequential chain at quadratic sequence-length cost", "Verify causal attention masks block future tokens cleanly during autoregressive decoding"),
                new ConceptFact("Random Forest Bagging vs Boosting", "Ensemble methods averaging independent deep trees (Bagging) vs sequentially fitting residual errors (Boosting)", "Random Forest decorrelates bootstrap trees via random feature subsets; Boosting reduces bias stepwise", "Delivers top accuracy cleanly on tabular structured datasets without fragile scaling", "Unconstrained boosted trees overfit noisy labels rapidly without early stopping or shallow depths", "Tune learning rate; max_depth; and early stopping on validation loss for Gradient Boosting", "Bagging drops variance safely in parallel whereas Boosting cuts bias iteratively with higher care", "Compare cross-validated calibration curves and feature importance across both families"),
                new ConceptFact("One-Hot vs Ordinal Feature Encoding", "Feature representations mapping nominal categories cleanly to orthogonal indicators vs ordered numbers", "One-Hot allocates binary indicator columns per category so linear weights treat classes symmetrically", "Prevents linear/distance models from inventing fake ordinal math (`CSE < ECE < IT`)", "High-cardinality IDs with 10,000 values blow up sparse memory under naive One-Hot Encoding", "Use One-Hot for low-cardinality categories and target/entity embeddings cleanly for high cardinality", "Tree models tolerate label encoding better than linear/kNN models requiring orthogonal indicators", "Audit categorical pipelines confirming unseen test categories map cleanly without crashes"),
                new ConceptFact("L1 (Lasso) vs L2 (Ridge) Regularization", "Penalty terms shrinking model weights cleanly via absolute magnitude (L1) vs squared magnitude (L2)", "L1 drives uninformative weights cleanly to zero (sparse selection); L2 distributes weight shrinkage evenly", "Controls overfitting cleanly across correlated or high-dimensional feature spaces", "Applying heavy regularization without standardizing feature scales penalizes smaller-unit features unfairly", "Standardize continuous features (`mean=0, std=1`) strictly before applying L1/L2 penalties", "L1 yields interpretable sparse feature subsets whereas L2 stabilizes collinear weights cleanly", "Plot validation error vs regularization strength lambda cleanly using log-scale grid search")
        );
    }

    private static List<ConceptFact> softwareEngConcepts() {
        return List.of(
                new ConceptFact("Agile Iterative Sprints vs Waterfall", "Delivery models favoring short inspect-and-adapt sprints vs single sequential upfront phases", "Delivers working tested increments every 1-3 weeks to validate evolving user priorities early", "Surfaces requirement misunderstandings early before months of wasted engineering", "Running Agile without automated tests turns fast sprints into accumulating regression bugs", "Pair short Agile sprints cleanly with automated CI tests and concrete Definition-of-Done gates", "Adapts to shifting needs swiftly whereas Waterfall suits fixed regulatory hardware specs", "Track cycle time and escaped defect counts per sprint cleanly"),
                new ConceptFact("Testing Pyramid (Unit; Integration; E2E)", "Layered test balance prioritizing fast isolated unit tests alongside targeted integration and E2E suites", "Runs thousands of millisecond unit checks continuously; targeted integration checks verify real DB/APIs", "Provides rapid CI feedback while keeping real-world wiring regressions covered", "Inverting into a slow fragile E2E UI-only cone creates flaky hour-long builds ignored by teams", "Isolate domain logic for unit checks and keep integration tests cleanly verifying SQL/API boundaries", "Balances test execution speed and diagnostic precision against realism", "Track build pipeline duration and isolate flaky UI waits cleanly"),
                new ConceptFact("High Cohesion & Low Coupling", "Design guideline keeping closely related logic together inside modules while minimizing cross-module tangles", "Organizes focused single-responsibility modules behind clean stable method signatures", "Localizes code changes cleanly so editing one module rarely breaks unrelated parts", "God-classes mixing UI HTML; SQL; and business rules trigger cascading regressions everywhere", "Split monolithic handlers cleanly into small single-purpose cohesive functions", "Improves readability and safe refactoring vastly over quick copy-paste shortcuts", "Audit class imports and circular package dependencies regularly in CI"),
                new ConceptFact("SOLID Open-Closed Principle (OCP)", "Design rule enabling behavior extension cleanly via new implementations without modifying tested core logic", "Introduces shared polymorphism/tables/interfaces so adding a variant plugs in seamlessly", "Protects stable core algorithms from risky repeated if/elif edits across every new case", "Branching giant switch statements across 10 files forces risky edits per new format/provider", "Parameterize variants via lookup maps/interfaces rather than scattering special-case branches", "Modest upfront interface abstraction avoids brittle surgical core edits over time", "Test adding a mock new variant cleanly without editing existing handler logic"),
                new ConceptFact("SOLID Dependency Inversion (DIP)", "Architecture decoupling high-level business rules cleanly from concrete low-level infrastructure drivers", "Domain core defines repository interfaces implemented downstream by SQL/HTTP adapters", "Allows swapping databases/providers cleanly and testing domain rules completely in memory", "Hardwiring concrete vendor clients directly inside domain methods forces live network calls in unit tests", "Inject interfaces through constructors cleanly rather than instantiating concrete drivers inline", "Slight interface boilerplate eliminates tight infrastructure lock-in", "Verify core service unit tests execute rapidly without external DB connections"),
                new ConceptFact("Continuous Integration (CI)", "Automated practice building; linting; and testing every commit upon push to shared branches", "Verifies clean merges rapidly inside reproducible clean-room build runners", "Prevents 'works on my machine' drift and surfaces broken merges within minutes", "Committing broken builds and disabling failing checks erodes team confidence completely", "Block merges to main automatically whenever CI syntax; lint; or tests fail", "Short upfront runner setup saves massive manual integration debugging hours", "Keep main branch green continuously with fast deterministic test targets"),
                new ConceptFact("Mutation Testing vs Line Coverage", "Quality verification measuring whether tests detect injected bugs vs merely executing lines", "Mutates `<` to `<=` or flips booleans checking if test assertions catch the introduced fault", "Exposes weak assertionless tests that artificially inflate 90%+ line coverage reports", "Chasing 100% line coverage purely via unasserted smoke calls misses real logic bugs completely", "Assert exact boundary return values; invariants; and negative error paths cleanly", "Higher CPU cost than coverage counters while proving real bug-detection strength", "Audit critical boundary tests checking off-by-one mutations fail cleanly"),
                new ConceptFact("Blue-Green Release Cutover", "Zero-downtime deployment maintaining parallel live (Blue) and staged (Green) environments", "Verifies Green end-to-end before flipping router traffic cleanly; keeping instant Blue rollback ready", "Eliminates maintenance downtime windows and slashes rollback recovery to seconds", "Destructive database column drops prior to cutover break instant rollback to Blue code", "Use backward-compatible additive schema migrations across consecutive release steps", "Briefly uses double compute capacity during cutover for extreme release safety", "Test simulated instant traffic rollback back to Blue cleanly under active load"),
                new ConceptFact("Idempotent Event Consumers", "Reliable message processing ensuring duplicate redeliveries yield identical final system state", "Records processed message IDs cleanly or structures updates idempotently inside atomic transactions", "Prevents duplicate billing or duplicate emails under at-least-once broker retries", "Treating message queues as strictly exactly-once creates silent duplicates on network timeouts", "Enforce unique event_id constraints cleanly inside consumer DB transactions", "Eliminates complex distributed 2PC coordination while guaranteeing clean safety", "Replay identical test messages twice verifying DB counts increase strictly once"),
                new ConceptFact("Small Incremental Pull Requests", "Engineering discipline keeping reviewed change sets small; focused; and easy to verify", "Breaks large epics cleanly behind feature flags or staged PR commits", "Accelerates thorough human review; cuts merge conflicts; and catches subtle defects early", "Bundling 5,000-line multi-week rewrites triggers rubber-stamp approvals and nasty bugs", "Keep PRs focused to single logical changes with clear targeted tests", "More frequent small merges keep delivery smooth compared to painful batch integrations", "Measure median PR review turnaround and merge-conflict rate cleanly")
        );
    }

    private static List<ConceptFact> probabilityConcepts() {
        return List.of(
                new ConceptFact("Probability Axioms & Mutual Exclusion", "Kolmogorov axioms binding probabilities in [0,1] summing to 1, with additive unions for disjoint events", "Disjoint outcomes share zero overlap `P(A ∩ B) = 0` so `P(A ∪ B) = P(A) + P(B)`", "Anchors valid sample-space reasoning before modeling conditional dependencies", "Summing probabilities of overlapping events blindly double-counts `P(A ∩ B)` past 1.0", "Subtract `P(A ∩ B)` via Inclusion-Exclusion whenever events are not strictly disjoint", "General union formula cleanly generalizes mutually exclusive sum shortcuts", "Verify sample-space event partitions sum exactly to 1.0 without gaps"),
                new ConceptFact("Statistical Independence vs Disjointness", "Property where knowing B gives zero information about A (`P(A ∩ B) = P(A)P(B)`)", "Knowing event B neither boosts nor reduces event A's likelihood across trials", "Simplifies joint probability computation across independent repeated trials (`p^k`)", "Confusing mutually exclusive (`P(A∩B)=0`) with independent causes fatal probability errors", "Remember positive disjoint events are strongly dependent: if A happens, B cannot!", "Factoring `P(A)*P(B)` holds ONLY when independence is physically/statistically justified", "Check explicitly whether `P(A|B) == P(A)` holds across problem assumptions"),
                new ConceptFact("Bayes' Theorem & Base-Rate Fallacy", "Conditional inversion rule updating prior likelihoods consistently with new test evidence", "Computes `P(H|E) = P(E|H)P(H) / P(E)` weighting accuracy against underlying prior prevalence", "Prevents dramatic overestimation of positives when screening rare conditions", "Ignoring rare 0.1% prior base rates mistakes 99% sensitive tests as 99% predictive", "Always normalize posteriors across BOTH true positives and false positives in the whole population", "Incorporates prior context rigorously vs naive likelihood-only intuition", "Verify posterior probabilities sum cleanly across all hypotheses to 1.0"),
                new ConceptFact("Central Limit Theorem (CLT)", "Fundamental convergence law showing sums/means of i.i.d. random variables approach Normal shape", "As sample size n grows (finite variance), normalized averages converge cleanly to `N(μ, σ²/n)`", "Lets analysts build valid confidence intervals even when raw underlying metrics are skewed", "Applying small-sample CLT assumptions blindly on n=3 heavy-tailed Pareto data breaks normality", "Verify finite variance and adequate n (or use bootstrap intervals) on skewed financial data", "Explains ubiquitous Normal sampling distributions without requiring Normal raw populations", "Check sample standard error shrinks cleanly by `1 / sqrt(n)` across larger sample sizes"),
                new ConceptFact("Type I (α) vs Type II (β) Errors & Power", "Hypothesis-testing matrix balancing false alarm rejection of true null (α) vs missed real effects (β)", "Lowering rejection threshold α at fixed sample size n tightens burden of proof and raises miss rate β", "Quantifies sample-size power calculations before running expensive A/B experiments", "Running repeated checks until p < 0.05 (p-hacking) inflates false-discovery rates well beyond α", "Pre-register fixed sample sizes N using target power (`1 - β >= 0.80`) before peeking", "Only increasing sample size n shrinks BOTH α and β simultaneously", "Verify multiple-testing adjustments (Bonferroni/BH) when evaluating multiple metrics"),
                new ConceptFact("Mean vs Median under Skewed Distributions", "Central tendency metrics balancing exact arithmetic center (Mean) vs 50th-percentile rank center (Median)", "Outliers pull the arithmetic mean heavily into long tails while Median shifts solely with rank counts", "Prevents extreme outliers from distorting typical latency or salary reports", "Reporting mean latency alone hides severe p99 tail spikes or gets skewed by single outliers", "Report Median alongside p95/p99 percentiles (or IQR) on skewed real-world latency/income data", "Mean uses every numerical magnitude (ideal for total sums); Median resists extreme outlier skew", "Inspect histograms checking whether mean diverges substantially from median"),
                new ConceptFact("Variance; Standard Deviation & Covariance", "Spread metrics summing squared deviations cleanly, plus `2 * Cov(X, Y)` for correlated sums", "Computes `Var(X + Y) = Var(X) + Var(Y) + 2*Cov(X, Y)` capturing co-movement between assets", "Quantifies portfolio risk reduction when combining negatively correlated variables", "Adding variances blindly (`Var(X)+Var(Y)`) when X and Y move together underestimates risk severely", "Standardize units cleanly via Standard Deviation (`sqrt(Var)`) matching original measurement scale", "Variance adds linearly only under uncorrelated (`Cov=0`) independence", "Check correlation/covariance signs before aggregating multi-factor risk estimates"),
                new ConceptFact("Poisson Process Arrival Modeling", "Discrete distribution counting independent rare events occurring inside fixed windows at constant rate λ", "Models arrivals where probability in short intervals is proportional to length and memoryless", "Predicts server request bursts; call arrivals; and packet-loss counts cleanly via `P(k) = e^-λ λ^k / k!`", "Applying Poisson blindly to clustered bursty human arrivals violates independence/equal mean-variance (`μ=σ²`)", "Verify mean ≈ variance dispersion cleanly; use Negative Binomial when arrivals are over-dispersed", "Single-parameter rate λ captures count distributions over continuous intervals cleanly", "Check observed event intervals satisfy constant rate and exponential inter-arrival times"),
                new ConceptFact("Permutations vs Combinations", "Discrete counting splitting ordered arrangements (`nPr = n!/(n-r)!`) vs unordered selections (`nCr`)", "Dividing `nPr` by `r!` eliminates redundant re-orderings of the same chosen subset", "Solves committee selection; lottery odds; and cryptographic keyspace sizing accurately", "Forgetting to divide out identical repeated element swaps overcounts combinations by `r!`", "Ask strictly: does swapping two chosen items yield a meaningfully different outcome?", "Ordered sequences grow factorially faster than unordered subsets for `r >= 2`", "Sanity-check tiny cases (n=3, r=2) verifying exact explicit enumeration matches formula"),
                new ConceptFact("Correlation vs Causation", "Association metric measuring linear co-movement (`r ∈ [-1, +1]`) without establishing causal mechanism", "Confounding third variables or reverse causality frequently drive strong correlations between unrelated variables", "Guides safe data interpretation before deploying costly policy or product interventions", "Acting directly on observational correlations (e.g., ice cream vs sunburn) targets symptoms cleanly rather than root cause", "Use Randomized Controlled Trials (A/B tests) or causal graphs before claiming causal impact", "Linear correlation `r` also misses perfect non-linear relationships like `Y = X²` cleanly", "Plot scatter diagrams alongside `r` checking non-linear curves and potential confounders")
        );
    }

    private static List<ConceptFact> buildUniversalEngineeringConcepts(String topic) {
        return List.of(
                new ConceptFact("Problem Specification & Scope", "Explicit definition of inputs; invariants; constraints; and expected outputs for " + topic,
                        "Maps stakeholder requirements into testable formal boundaries before implementation starts",
                        "Eliminates ambiguous edge assumptions early when designing " + topic + " modules",
                        "Ambiguous assumptions lead teams to build incompatible " + topic + " components",
                        "Document concrete input/output examples and bounds before writing core logic",
                        "Modest upfront specification time saves costly late-stage architectural rewrites",
                        "Validate every boundary case directly against the written acceptance specification"),
                new ConceptFact("Core Conceptual Architecture", "Foundational structural model decomposing " + topic + " into clear responsibilities",
                        "Organizes interacting sub-modules along clean data and control flows cleanly",
                        "Makes complex workflows in " + topic + " comprehensible and cleanly extensible",
                        "Conflating unrelated concerns creates brittle tightly-coupled monoliths in " + topic,
                        "Group cohesive operations cleanly behind well-defined structural layers",
                        "Trades tiny interface indirection for clear long-term scalability and readability",
                        "Review architectural diagrams verifying acyclic dependency flows"),
                new ConceptFact("Boundary Value Handling", "Explicit validation governing empty; null; minimum; maximum; and malformed inputs in " + topic,
                        "Rejects invalid out-of-range states immediately at entry gates before processing begins",
                        "Stops silent data corruption and cascading runtime crashes in " + topic,
                        "Assuming every input stays well-formed causes overflow; null errors; or silent truncation",
                        "Write explicit guard clauses covering 0; 1; null; and upper-cap bounds cleanly",
                        "Fail-fast early validation beats deep cryptic downstream exceptions cleanly",
                        "Run automated fuzz/boundary assertions probing min/max and empty extremes"),
                new ConceptFact("Time Complexity & Algorithmic Scaling", "Asymptotic growth rate describing how " + topic + " runtime scales as workload size N grows",
                        "Avoids nested O(N^2) scans by choosing linear O(N) hashes; heaps; or indexed lookups",
                        "Prevents sudden sluggishness when " + topic + " moves from small samples to production scale",
                        "Naive quadratic loops acceptable at N=20 stall completely past N=100,000 items",
                        "Analyze dominant loop nesting and replace linear lookups with indexed maps",
                        "Simple brute-force suits small static N while O(N log N)/O(N) wins at real scale",
                        "Benchmark realistic large-N workloads watching response time growth curves"),
                new ConceptFact("Space & Memory Management", "Disciplined control over heap allocations; intermediate buffers; and resource cleanup in " + topic,
                        "Reuses bounded buffers or streaming iteration rather than copying full datasets repeatedly",
                        "Eliminates memory leaks and GC/OOM crashes in long-running " + topic + " tasks",
                        "Allocating unbounded per-item intermediate copies exhausts physical RAM on large inputs",
                        "Stream large inputs incrementally and release native handles deterministically",
                        "Trades slight in-place algorithmic care cleanly for steep RAM footprint savings",
                        "Monitor heap/memory plateaus across repeated multi-thousand iteration runs"),
                new ConceptFact("Caching & Spatial Locality", "Speeding frequent " + topic + " lookups via contiguous data placement or fast intermediate stores",
                        "Keeps hot read-heavy results or contiguous structs aligned near fast cache/memory layers",
                        "Cuts repeated costly recomputation and slashes average latency across hot paths",
                        "Serving un-invalidated stale caches after updates causes silent consistency bugs",
                        "Design explicit cache invalidation TTLs or write-through hooks before caching",
                        "Massive read-latency gain balanced strictly against cache-invalidation freshness rules",
                        "Verify cache updates or evictions reflect state changes cleanly on next read"),
                new ConceptFact("Error Handling & Graceful Degradation", "Structured fault paths translating failures into safe fallback behavior and clear diagnostics",
                        "Catches recoverable exceptions cleanly while preserving system state consistency",
                        "Keeps partial failures in " + topic + " from crashing unrelated healthy user flows",
                        "Swallowing exceptions in silent empty blocks hides critical bugs indefinitely",
                        "Surface actionable error messages and preserve safe atomic state upon rollback",
                        "Predictable safe fail-closed behavior vs risky optimistic silent continuation",
                        "Inject simulated failure exceptions checking clean rollback and actionable logs"),
                new ConceptFact("Concurrency & State Synchronization", "Safe coordination governing shared mutable state across parallel threads or requests in " + topic,
                        "Protects compound read-modify-write steps cleanly with atomics; locks; or immutability",
                        "Allows parallel execution safely across modern multi-core hardware",
                        "Unguarded shared variables suffer subtle race conditions and lost updates intermittently",
                        "Prefer immutable data or isolated state; synchronize strictly minimal critical sections",
                        "Fine-grained or lock-free coordination scales far better than coarse global locks",
                        "Run concurrent stress iterations verifying invariant sums hold after parallel load"),
                new ConceptFact("Interface Contracts & Abstraction", "Clean API boundaries specifying exact pre-conditions; post-conditions; and types in " + topic,
                        "Decouples callers cleanly from internal implementation details via stable contracts",
                        "Lets independent teams evolve or swap internals in " + topic + " safely without breakage",
                        "Leaking raw internal state forces fragile edits across every calling module",
                        "Keep external APIs concise; immutable where feasible; and strictly validated",
                        "Tiny abstraction overhead enables clean modular testing and replacement",
                        "Write contract tests validating inputs; return shapes; and error statuses"),
                new ConceptFact("Idempotency & Safe Retries", "Property ensuring repeating an identical " + topic + " request multiple times leaves state unchanged",
                        "Tracks deduplication keys or performs declarative state replacement cleanly",
                        "Enables safe network retries on transient hiccups without duplicate side effects",
                        "Non-idempotent side effects execute twice whenever users double-click or networks retry",
                        "Guard mutations with unique request keys or check existing records before inserting",
                        "Minor lookup overhead prevents severe duplicate-processing corruption cleanly",
                        "Invoke identical operations sequentially confirming single net state transition"),
                new ConceptFact("Deduplication & Normalization", "Standardizing raw inputs and stripping redundant duplicates cleanly across " + topic + " workflows",
                        "Applies canonical casing/whitespace normalization paired with Set/similarity filters",
                        "Keeps storage; outputs; and UI lists crisp without noisy duplicate items",
                        "Comparing raw unnormalized strings misses near-duplicates differing solely by case/spaces",
                        "Normalize inputs canonically before comparing keys or inserting into collections",
                        "Strict unique normalization keeps downstream outputs 100% clean and compact",
                        "Test inputs containing trailing spaces; mixed casing; and repeated items cleanly"),
                new ConceptFact("Deterministic Reproducibility", "Ensuring identical inputs produce consistent repeatable outcomes in " + topic + " unless randomness is explicit",
                        "Controls timestamps; seeds; sorting orders; and floating-point tolerances explicitly",
                        "Makes bugs reliably reproducible and automated regression checks rock-solid",
                        "Relying on unordered Map iteration or wall-clock race timing causes flaky failures",
                        "Sort unordered keys deterministically before rendering or comparing outputs",
                        "Predictable sorted determinism beats brittle order-dependent assertions everywhere",
                        "Run verification checks multiple times confirming zero flaky order changes"),
                new ConceptFact("Input Sanitization & Security", "Neutralizing untrusted user inputs cleanly before parsing; storing; or rendering in " + topic,
                        "Escapes output delimiters and binds parameters strictly separately from executable syntax",
                        "Blocks injection; delimiter splitting bugs; and privilege escalations at entry points",
                        "Passing raw strings straight into SQL; HTML; or delimited fields creates security holes",
                        "Validate format patterns strictly at entry and encode per target context on output",
                        "Zero-trust validation at every boundary keeps security defenses layered",
                        "Fuzz inputs with special characters (quotes; brackets; scripts; commas) verifying safe handling"),
                new ConceptFact("Observability & Diagnostic Logging", "Structured visibility tracking metrics; latencies; and failure causes across " + topic + " executions",
                        "Emits structured context (correlation IDs; latency; status; counts) cleanly at key stages",
                        "Cuts production root-cause diagnosis time from hours down to minutes",
                        "Silent zero-log failures or console noise lacking context leave operators blind",
                        "Log contextual state cleanly on anomalies while avoiding sensitive secret leaks",
                        "Balanced structured telemetry beats blind printf flooding cleanly",
                        "Verify error scenarios emit clear non-sensitive diagnostics tracing the exact fault"),
                new ConceptFact("Configuration Externalization", "Separating environment-specific parameters and secrets out of core " + topic + " code cleanly",
                        "Loads runtime settings; thresholds; and credentials cleanly from config/env overrides",
                        "Lets identical tested artifacts promote cleanly from local dev to staging and production",
                        "Hardcoding localhost URLs; dates; or API keys breaks deployment portability completely",
                        "Centralize defaults safely and validate required runtime config right on boot",
                        "Clean environment flexibility without editing or recompiling source binaries",
                        "Test booting with alternate environment parameters verifying overrides take effect"),
                new ConceptFact("Incremental Migration & Compatibility", "Safely evolving schemas; formats; or rules in " + topic + " without breaking existing persisted state",
                        "Uses backward-compatible additive defaults and graceful fallback readers cleanly",
                        "Protects existing live users and stored records during upgrades without downtime",
                        "Breaking field renames or hard assumptions wipe legacy data unexpectedly",
                        "Support smooth dual-read fallbacks while writing clean canonical new formats",
                        "Modest migration logic guards continuity across legacy and modern records",
                        "Test reading legacy saved payloads through updated modern handlers cleanly"),
                new ConceptFact("Unit Verification & Isolation", "Fine-grained automated checks validating individual " + topic + " helpers independently",
                        "Exercises happy paths; edge values; and error throws quickly with lightweight doubles",
                        "Gives instant local confidence during refactoring and feature additions",
                        "Skipping unit tests until manual end-to-end QA leaves subtle logic bugs hidden late",
                        "Keep helpers pure and small so unit assertions stay concise and fast",
                        "High-speed local feedback complements slower full-stack integration verification",
                        "Confirm all edge branches and negative assertions fail loudly when logic is broken"),
                new ConceptFact("Integration & End-to-End Verification", "Testing real multi-layer wiring (API -> Service -> Persistence -> UI) across " + topic,
                        "Verifies serialization; permissions; transactions; and UI flows work seamlessly together",
                        "Catches schema mismatches; proxy issues; and permission leaks missed by pure unit mocks",
                        "Relying strictly on mocked unit tests misses real DB query or HTTP route breaks",
                        "Pair targeted integration checks on critical user journeys alongside unit suites",
                        "Comprehensive confidence across real boundaries despite marginally longer runtime",
                        "Execute realistic create-read-update-verify flows confirming persisted truth"),
                new ConceptFact("Fault Isolation & Blast Radius Control", "Partitioning failures inside narrow sub-components so one fault does not cascade across " + topic,
                        "Applies timeouts; bulkheads; and circuit-breaker limits around external or optional paths",
                        "Preserves core essential functionality cleanly even when auxiliary sub-features degrade",
                        "Infinite blocking waits without timeouts exhaust worker pools globally on one slow call",
                        "Enforce strict connect/read timeouts and isolated fallback handlers on external calls",
                        "Bounded graceful degradation beats total system hangs cleanly under stress",
                        "Simulate hung downstream delays verifying healthy modules keep responding promptly"),
                new ConceptFact("Data Integrity & Invariant Enforcement", "Preserving core mathematical and relational rules permanently across all " + topic + " operations",
                        "Asserts valid ranges; uniqueness; and parent-child consistency before committing updates",
                        "Guarantees stored data stays trustworthy across complex concurrent edits",
                        "Allowing partial unvalidated writes corrupts downstream calculations and reports silently",
                        "Enforce invariants inside central domain services rather than relying only on client UI",
                        "Central server-side invariant checks prevent API bypasses cleanly",
                        "Attempt invalid invariant-breaking requests directly against API endpoints expecting clean 4xx rejection"),
                new ConceptFact("Performance Profiling & Bottleneck Analysis", "Measuring actual CPU; memory; and I/O hotspots empirically before optimizing " + topic,
                        "Uses timing histograms and profiler flamegraphs to target genuine slow critical paths",
                        "Focuses optimization effort cleanly where real workload time is spent",
                        "Blind micro-optimizations complicate code unnecessarily while missing the true 90% bottleneck",
                        "Benchmark realistic workloads first; optimize top bottlenecks; then re-measure cleanly",
                        "Empirical clarity wins over premature complexity reliably",
                        "Compare before-and-after p50/p95 timings confirming measurable net improvement"),
                new ConceptFact("Maintainability & Code Simplicity", "Structuring " + topic + " logic via small single-purpose helpers without duplicated branches",
                        "Extracts shared parameterized helpers rather than copy-pasting nearly identical blocks",
                        "Cuts bug surface area sharply so fixes apply cleanly in one authoritative place",
                        "Duplicating nearly identical logic creates inconsistent bug fixes across divergent copies",
                        "Refactor shared rules into one clean well-named helper with explicit inputs",
                        "Readable simplicity accelerates onboarding and prevents accidental logic drift cleanly",
                        "Review diffs checking zero duplicate copy-pasted logic blocks remain"),
                new ConceptFact("Documentation & Self-Explanatory Naming", "Concise docstrings and clear domain identifiers explaining why non-obvious invariants exist in " + topic,
                        "Documents preconditions; tricky edge reasons; and public contracts cleanly near code",
                        "Helps future maintainers preserve critical subtle safeguards without breaking fixes",
                        "Cryptic single-letter names and missing 'why' notes cause accidental regressions later",
                        "Name helpers by exact domain purpose and document non-obvious invariant reasons briefly",
                        "Clear code paired with concise 'why' comments beats verbose outdated docs cleanly",
                        "Check new public functions expose clear parameter expectations and return contracts"),
                new ConceptFact("Scalability & Partitioning Strategy", "Designing " + topic + " workloads to scale smoothly across growing users; classes; or datasets",
                        "Eliminates global locks and splits lookups cleanly by scoped keys (section; semester; topic)",
                        "Sustains steady low latency as multi-year historical data accumulates",
                        "Unfiltered `findAll()` scans without scoping slow down exponentially across multi-year growth",
                        "Scope queries cleanly by indexed partition keys and batch bulk aggregations",
                        "Scoped partitioned lookups stay fast seamlessly across years of production growth",
                        "Test performance behavior with multi-thousand-record populated datasets cleanly"),
                new ConceptFact("Regression Prevention & CI Gates", "Automated checks locking fixed defects permanently so solved bugs never reappear in " + topic,
                        "Converts every diagnosed edge bug into a permanent automated test assertion",
                        "Builds compounding reliability across successive releases without manual re-checking",
                        "Fixing defects manually without regression tests invites silent re-breakage during future edits",
                        "Add targeted unit/integration test coverage immediately alongside every bug fix",
                        "Minimal extra test writing guarantees durable long-term codebase confidence",
                        "Confirm new tests fail before the fix and stay permanently green afterward")
        );
    }
}
