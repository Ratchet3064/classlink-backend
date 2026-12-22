package me.asell.classlink.demo;

import java.util.List;
import java.util.Random;

/** Common Sri Lankan first names and surnames, and made-up school names, for the demo students. */
final class DemoNames {

    static final List<String> FIRST_NAMES = List.of(
            "Kasun", "Dilini", "Tharindu", "Nethmi", "Sahan", "Ishara", "Chamodi", "Pasindu", "Hiruni",
            "Ravindu", "Sachini", "Yasiru", "Anjali", "Dinuka", "Kavindi", "Lahiru", "Methmi", "Nadun",
            "Oshadi", "Ramesh", "Senuri", "Thisara", "Umesha", "Vihanga", "Imesha", "Kavya", "Arun",
            "Priya", "Karthik", "Nisha", "Fathima", "Ahamed", "Rifka", "Shenal", "Gayathri", "Janith");

    static final List<String> SURNAMES = List.of(
            "Perera", "Fernando", "Silva", "Jayasinghe", "Wickramasinghe", "Bandara", "Dissanayake",
            "Herath", "Rajapaksha", "Gunawardena", "Senanayake", "Kumara", "Rathnayake", "Weerasinghe",
            "Liyanage", "Samarasinghe", "Sivakumar", "Rajendran", "Nazeer", "Mendis", "Abeysekara");

    /** Fictional schools (any match with a real school is by chance). */
    static final List<String> SCHOOLS = List.of(
            "Hillview College", "Lakeside Maha Vidyalaya", "Green Valley Girls' School",
            "Riverbend Central College", "Sunrise Vidyalaya", "Palm Grove College");

    /** Comments a teacher might write next to a mark: for a strong, a middling and a weak result. */
    static final List<String> FEEDBACK_GOOD = List.of(
            "Well done. Keep practising past papers.",
            "Clear working throughout. Watch the units in the last answer.",
            "Excellent. Try the challenge questions next week.");
    static final List<String> FEEDBACK_MIDDLE = List.of(
            "Good effort. Revise the definitions and try the extra questions.",
            "Careless mistakes cost marks: check each step.",
            "Structured answers are improving. Show all your working.");
    static final List<String> FEEDBACK_WEAK = List.of(
            "Let's go through this paper together after class.",
            "Needs more practice on the basics: see the tutorial sheet.",
            "Several questions left blank. Please attend the revision session.");

    private DemoNames() {
    }

    static String pick(List<String> list, Random random) {
        return list.get(random.nextInt(list.size()));
    }
}
