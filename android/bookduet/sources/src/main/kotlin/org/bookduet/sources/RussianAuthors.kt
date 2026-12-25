package org.bookduet.sources

/**
 * English libraries write a Russian author in English even on a Russian book, where the cover and Russian libraries
 * have the name in Russian. These are the authors such libraries have Russian books of, and the other classics.
 */
internal val RussianAuthors = """
    Afanasyev Александр Афанасьев
    Akhmatova Анна Ахматова
    Andreyev Леонид Андреев
    Annensky Иннокентий Анненский
    Aykhenvald Юлий Айхенвальд
    Baratynsky Евгений Баратынский
    Belinsky Виссарион Белинский
    Bely Андрей Белый
    Blok Александр Блок
    Bryusov Валерий Брюсов
    Bulgakov Михаил Булгаков
    Bunin Иван Бунин
    Chekhov Антон Чехов
    Chernyshevsky Николай Чернышевский
    Chirikov Евгений Чириков
    Danilevsky Григорий Данилевский
    Derzhavin Гавриил Державин
    Dostoevsky Фёдор Достоевский
    Dostoyevsky Фёдор Достоевский
    Ehrenburg Илья Эренбург
    Eikhenbaum Борис Эйхенбаум
    Fet Афанасий Фет
    Garshin Всеволод Гаршин
    Gogol Николай Гоголь
    Goncharov Иван Гончаров
    Gorky Максим Горький
    Griboedov Александр Грибоедов
    Griboyedov Александр Грибоедов
    Gul Роман Гуль
    Gumilyov Николай Гумилёв
    Herzen Александр Герцен
    Jabotinsky Владимир Жаботинский
    Karamzin Николай Карамзин
    Khodasevich Владислав Ходасевич
    Korolenko Владимир Короленко
    Krylov Иван Крылов
    Kuprin Александр Куприн
    Kuzmin Михаил Кузмин
    Lermontov Михаил Лермонтов
    Leskov Николай Лесков
    Lokhvitskaya Мирра Лохвицкая
    Mandelstam Осип Мандельштам
    Mayakovsky Владимир Маяковский
    Nekrasov Николай Некрасов
    Ostrovsky Александр Островский
    Pushkin Александр Пушкин
    Rachinskii Сергей Рачинский
    Remizov Алексей Ремизов
    Saltykov-Shchedrin Михаил Салтыков-Щедрин
    Severyanin Игорь Северянин
    Shengeli Георгий Шенгели
    Shervinsky Сергей Шервинский
    Teffi Надежда Тэффи
    Turgenev Иван Тургенев
    Tyutchev Фёдор Тютчев
    Venevitinov Дмитрий Веневитинов
    Yershov Пётр Ершов
    Yesenin Сергей Есенин
    Zamyatin Евгений Замятин
    Zaytsev Борис Зайцев
    Zhukovsky Василий Жуковский
""".trimIndent().lines().associate {
    it.substringBefore(' ') to it.substringAfter(' ')
} +
    // Of these there are more with the same last name.
    mapOf(
        "Leo Tolstoy" to "Лев Толстой",
        "Aleksey Tolstoy" to "Алексей Толстой",
        "Vyacheslav Ivanov" to "Вячеслав Иванов",
        "Georgy Ivanov" to "Георгий Иванов"
    )
