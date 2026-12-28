package com.internshipradar.scoring;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Technical terms we look for in resume text, so a user doesn't have to type every skill twice.
 * Deliberately leaves out terms that are ordinary English or too generic to mean anything
 * ("Go", "R", "C", "Spring", "Security", "Networking", "Agile"); users can still list those under skills.
 */
public final class SkillVocabulary {

    static final List<String> TERMS = List.of(
            // languages
            "Java", "Python", "JavaScript", "TypeScript", "C++", "C#", "Golang", "Rust", "Kotlin", "Swift",
            "Ruby", "Scala", "PHP", "Haskell", "Elixir", "Objective-C", "MATLAB", "Bash", "SQL", "Solidity",
            "Verilog", "VHDL", "Dart", "Lua", "Perl", "Julia",
            // web and mobile
            "React", "React Native", "Angular", "Vue", "Next.js", "Node.js", "Express.js", "HTML", "CSS",
            "Tailwind", "GraphQL", "REST", "Spring Boot", "Django", "Flask", "FastAPI", "Ruby on Rails",
            ".NET", "iOS", "Android", "SwiftUI", "Flutter",
            // data and ML
            "PostgreSQL", "MySQL", "MongoDB", "Redis", "SQLite", "DynamoDB", "Cassandra", "Elasticsearch",
            "Kafka", "Spark", "Hadoop", "Airflow", "dbt", "Snowflake", "BigQuery", "Pandas", "NumPy",
            "scikit-learn", "PyTorch", "TensorFlow", "Keras", "Jupyter", "Tableau", "Excel", "Statistics",
            "Machine Learning", "Deep Learning", "NLP", "Computer Vision", "LLM", "Reinforcement Learning",
            "Data Analysis", "Data Visualization", "A/B Testing",
            // infrastructure and practices
            "AWS", "GCP", "Azure", "Docker", "Kubernetes", "Terraform", "Linux", "Git", "CI/CD",
            "Microservices", "Distributed Systems", "Computer Networks", "Cryptography", "Embedded Systems",
            "Firmware", "FPGA", "Operating Systems", "Compilers", "Data Structures", "Algorithms",
            "Object-Oriented", "Unit Testing",
            // design and tools
            "Figma", "Unity", "Unreal", "Blender", "CAD", "SolidWorks", "ROS");

    private SkillVocabulary() {
    }

    /** The profile's skills plus any vocabulary term found in the resume, without repeats. */
    public static List<String> effectiveSkills(List<String> listedSkills, String resumeText) {
        Set<String> lower = new LinkedHashSet<>();
        Set<String> result = new LinkedHashSet<>();
        for (String s : listedSkills) {
            if (lower.add(s.toLowerCase())) {
                result.add(s);
            }
        }
        for (String term : TextMatch.findAll(resumeText, TERMS)) {
            if (lower.add(term.toLowerCase())) {
                result.add(term);
            }
        }
        return List.copyOf(result);
    }
}
