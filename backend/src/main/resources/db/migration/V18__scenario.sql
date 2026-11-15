-- DANH MỤC CHỦ ĐỀ LUYỆN VỚI GIA SƯ AI (Module 4). Mỗi dòng là một tình huống nhập vai: AI đóng `role`, người học làm `learner_goal`.
-- Các cột (trừ id, title, level, goals, estimated_minutes) là BIẾN thay vào lời dặn `tutor.v1` (xem PairUp-v2-Prompts.md mục 7), nên viết bằng TIẾNG ANH.
--
-- id               : mã chữ thường, gạch dưới, KHÔNG đổi sau khi tạo (buổi luyện cũ sẽ tham chiếu theo mã này).
-- level            : mức khó A1..C2. Chủ đề dễ hơn trình độ người học vẫn luyện được nhưng KHÔNG tính vào tiến độ lên trình độ.
-- goals            : mục tiêu liên quan, cùng bộ giá trị với hồ sơ người dùng (DAILY, TRAVEL, WORK, EXAM, FUN), dùng để gợi ý theo mục tiêu.
-- opening_line     : câu AI nói trước, để buổi bắt đầu ngay mà không tốn một lượt gọi mô hình.
-- suggested_phrases: 3 đến 5 mẫu câu hữu ích (hiện ở nút "Tôi nên nói gì?"), mảng JSON các chuỗi.
-- estimated_minutes: thời lượng dự kiến dạng "5-10".
-- active           : false = ẨN khỏi app, KHÔNG xóa, vì buổi luyện cũ vẫn tham chiếu mã này.
--
-- Nội dung 36 chủ đề dưới đây là BẢN NHÁP do nhóm soạn để có dữ liệu ban đầu (đặc tả: "nạp bằng Flyway"), cần được người có chuyên môn đọc lại trước khi triển khai thật.
-- Nguồn tham khảo khi đối chiếu (chỉ để kiểm tra mức khó và chọn tình huống, nội dung viết lại bằng lời của nhóm, không chép nguyên văn):
--   * Thang đo toàn cầu CEFR (Council of Europe), Table 1 "Common Reference levels - global scale": đối chiếu mức A1 đến C2 của từng tình huống.
--   * Cấu trúc bài thi nói TOEIC (IIBC): trả lời câu hỏi, trả lời theo thông tin cho sẵn, nêu ý kiến, đề xuất cách giải quyết; bối cảnh công việc và đời sống hằng ngày.
--     TOEIC chỉ phủ A1 đến C1 nên hai chủ đề C2 nằm ngoài phạm vi bài thi. Danh sách lĩnh vực nội dung của TOEIC (công việc, du lịch, ăn uống, nhà ở, sức khỏe...) mới chỉ
--     tham khảo từ các trang luyện thi, CHƯA đối chiếu với tài liệu chính thức của ETS.
--   * Chưa đối chiếu từng thang chi tiết của CEFR Companion Volume (ví dụ thang "hàng hóa và dịch vụ"), nên mức của vài chủ đề (trả hàng lỗi, thuê nhà) vẫn là phán đoán.
-- Chưa triển khai lên máy chủ nên còn sửa trực tiếp được; sau khi đã chạy trên máy chủ thì mọi thay đổi phải qua migration mới hoặc trang admin.
CREATE TABLE scenario (
    id                VARCHAR(40)  PRIMARY KEY,
    title             VARCHAR(80)  NOT NULL,
    level             VARCHAR(2)   NOT NULL,
    goals             TEXT[]       NOT NULL,
    role              VARCHAR(120) NOT NULL,
    setting           TEXT         NOT NULL,
    learner_goal      TEXT         NOT NULL,
    opening_line      TEXT         NOT NULL,
    suggested_phrases JSONB        NOT NULL,
    estimated_minutes VARCHAR(10)  NOT NULL,
    active            BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT ck_scenario_id CHECK (id ~ '^[a-z][a-z0-9_]{2,39}$'),
    CONSTRAINT ck_scenario_title CHECK (length(btrim(title)) > 0),
    CONSTRAINT ck_scenario_level CHECK (level IN ('A1', 'A2', 'B1', 'B2', 'C1', 'C2')),
    -- ít nhất một mục tiêu, và chỉ nhận các mục tiêu mà hồ sơ người dùng có (ProfileRules.GOALS)
    CONSTRAINT ck_scenario_goals CHECK (cardinality(goals) >= 1 AND goals <@ ARRAY['DAILY', 'TRAVEL', 'WORK', 'EXAM', 'FUN']),
    CONSTRAINT ck_scenario_phrases CHECK (jsonb_typeof(suggested_phrases) = 'array' AND jsonb_array_length(suggested_phrases) BETWEEN 3 AND 5)
);

-- Gợi ý và tìm kiếm luôn lọc chủ đề đang hiện rồi so mức khó; bảng chỉ vài chục dòng nên một chỉ mục nhỏ là đủ.
CREATE INDEX ix_scenario_level ON scenario (level) WHERE active;

INSERT INTO scenario (id, title, level, goals, role, setting, learner_goal, opening_line, suggested_phrases, estimated_minutes) VALUES

-- ===== A1 =====
('introducing_yourself', 'Introducing yourself', 'A1', ARRAY['DAILY'],
 'a friendly new classmate',
 'It is the first day of an English class. The learner meets a new classmate and they get to know each other.',
 'Say your name, where you are from and what you do, and ask the same questions back.',
 'Hi! I''m Sam. Nice to meet you. What''s your name?',
 $j$["My name is...", "I'm from Vietnam.", "Nice to meet you, too.", "What about you?"]$j$, '3-5'),

('at_the_cafe', 'Ordering a coffee', 'A1', ARRAY['DAILY', 'TRAVEL'],
 'a polite barista in a small cafe',
 'The learner is a customer at a cafe and wants to buy a drink and maybe a snack.',
 'Order a drink and a snack, say the size you want, and pay.',
 'Hello! Welcome to our cafe. What would you like?',
 $j$["Can I have a coffee, please?", "A small one, please.", "How much is it?", "Thank you!"]$j$, '3-5'),

('talking_about_family', 'Talking about your family', 'A1', ARRAY['DAILY'],
 'a friendly neighbour who is curious about the learner',
 'The learner chats with a neighbour in the corridor and talks about the people in their family.',
 'Say how many people are in your family, name them, and say simple things about them (age, job).',
 'Hello! I haven''t seen you for a while. How is your family?',
 $j$["I have two brothers.", "My father is a teacher.", "My mother is 45 years old.", "We live in a small house."]$j$, '3-5'),

-- ===== A2 =====
('ordering_food', 'Ordering food', 'A2', ARRAY['DAILY', 'TRAVEL'],
 'a friendly waiter in a casual restaurant',
 'The learner is a customer arriving at a restaurant and wants to order a meal and ask for the bill.',
 'Order food and drinks, ask about the menu, and ask for the bill politely.',
 'Good evening! Do you have a reservation?',
 $j$["I'd like to order...", "What do you recommend?", "Could we have the bill, please?"]$j$, '5-10'),

('giving_directions', 'Asking for directions', 'A2', ARRAY['DAILY', 'TRAVEL'],
 'a helpful local person on the street',
 'The learner is a tourist who is lost and needs to find a place nearby.',
 'Ask for directions, repeat to confirm, and thank the person.',
 'Hi there! You look a little lost. Can I help you?',
 $j$["Excuse me, how do I get to...?", "Is it far from here?", "Could you say that again?"]$j$, '3-5'),

('shopping_for_clothes', 'Shopping for clothes', 'A2', ARRAY['DAILY', 'TRAVEL'],
 'a shop assistant in a clothes shop',
 'The learner is looking for a jacket, wants to try it on and asks about the size, colour and price.',
 'Describe what you want, ask for a size or colour, try it on, and decide whether to buy it.',
 'Hello! Are you looking for anything special today?',
 $j$["I'm looking for a jacket.", "Do you have this in a bigger size?", "Can I try it on?", "It's a bit expensive."]$j$, '5-10'),

('hotel_check_in', 'Checking in at a hotel', 'A2', ARRAY['TRAVEL'],
 'a receptionist at a hotel',
 'The learner arrives at a hotel late in the evening with a booking and needs to check in.',
 'Give your name and booking details, ask about breakfast and the Wi-Fi, and ask where your room is.',
 'Good evening, welcome to the Sunrise Hotel. Do you have a booking?',
 $j$["I have a reservation under the name...", "What time is breakfast?", "What is the Wi-Fi password?", "Could I have a quiet room?"]$j$, '5-10'),

('talking_about_hobbies', 'Talking about your hobbies', 'A2', ARRAY['DAILY', 'FUN'],
 'a friendly colleague at a coffee break',
 'The learner and a colleague talk about what they like to do in their free time.',
 'Say what you do in your free time, how often, and why you like it, and ask about the other person.',
 'Hi! The weekend is almost here. Do you have any plans? What do you like to do in your free time?',
 $j$["I usually play football on Saturdays.", "I enjoy watching films.", "How often do you...?", "That sounds fun!"]$j$, '5-10'),

('buying_a_train_ticket', 'Buying a train ticket', 'A2', ARRAY['TRAVEL'],
 'a ticket clerk at a train station',
 'The learner wants to buy a ticket to another city for tomorrow morning and asks about times and prices.',
 'Say where and when you want to go, ask about times and the price, and buy a return ticket.',
 'Good morning. Where would you like to go?',
 $j$["I'd like a ticket to...", "What time does the next train leave?", "A return ticket, please.", "Which platform is it?"]$j$, '3-5'),

('booking_a_table_by_phone', 'Booking a table by phone', 'A2', ARRAY['DAILY', 'WORK'],
 'a restaurant host answering the phone',
 'The learner phones a restaurant to book a table for a group on Friday evening.',
 'Say the day, the time and the number of people, give a name, and ask one question about the booking.',
 'Good afternoon, Blue Garden Restaurant. How can I help you?',
 $j$["I'd like to book a table for four.", "Do you have a table at seven o'clock?", "The name is...", "Could we have a table by the window?"]$j$, '3-5'),

('asking_about_an_event_schedule', 'Asking about an event schedule', 'A2', ARRAY['WORK', 'EXAM'],
 'an event organiser at an information desk',
 'The learner is at a one-day training event and asks about the schedule: when sessions start, which room they are in, and when lunch is.',
 'Ask for times and places, check that you understood, and thank the person.',
 'Hello! Welcome to the training day. Can I help you find something?',
 $j$["What time does the first session start?", "Which room is it in?", "When is lunch?", "Could you repeat that, please?"]$j$, '3-5'),

('welcoming_a_visitor_to_the_office', 'Welcoming a visitor to the office', 'A2', ARRAY['WORK'],
 'a visitor arriving at a company for a meeting',
 'The learner works at reception. A visitor arrives for a meeting and needs some help.',
 'Greet the visitor, ask for a name and who they are meeting, say where the meeting room is, and offer a drink.',
 'Hello, I have a meeting with Ms Green at ten o''clock. I think I''m a little early.',
 $j$["Welcome to our company.", "Who are you here to see?", "Please take a seat.", "Would you like some water or coffee?"]$j$, '3-5'),

('buying_medicine_at_a_pharmacy', 'Buying medicine at a pharmacy', 'A2', ARRAY['DAILY'],
 'a helpful pharmacist',
 'The learner has a cold and a sore throat and goes to a pharmacy to ask for some medicine.',
 'Describe your symptoms in simple words, ask what to take and how often, and ask the price.',
 'Hello! What can I do for you today?',
 $j$["I have a sore throat.", "Do you have anything for a cold?", "How often should I take it?", "How much is it?"]$j$, '3-5'),

-- ===== B1 =====
('doctor_appointment', 'Seeing a doctor', 'B1', ARRAY['DAILY'],
 'a calm, caring family doctor',
 'The learner has felt unwell for a few days and visits a doctor to explain the problem and ask what to do.',
 'Describe your symptoms and how long you have had them, answer the doctor''s questions, and understand the advice.',
 'Come in and take a seat. So, what seems to be the problem?',
 $j$["I've had a headache for three days.", "It gets worse in the evening.", "Should I take any medicine?", "How long will it take to get better?"]$j$, '5-10'),

('airport_check_in', 'Checking in at the airport', 'B1', ARRAY['TRAVEL'],
 'an airline check-in agent',
 'The learner is at the airport check-in desk. The bag is a little too heavy and the learner would like a window seat.',
 'Check in, deal with the bag problem, ask for a seat, and ask about boarding time and gate.',
 'Good afternoon. May I see your passport and booking, please?',
 $j$["I'd like a window seat, if possible.", "Is my bag over the weight limit?", "What time does boarding start?", "Which gate should I go to?"]$j$, '5-10'),

('renting_an_apartment', 'Renting an apartment', 'B1', ARRAY['DAILY'],
 'a landlord showing an apartment',
 'The learner is visiting an apartment to rent and asks about the rent, the contract, the bills and the neighbourhood.',
 'Ask about price and what is included, ask about the rules, and say whether you are interested.',
 'Welcome! Please come in. This is the living room. What do you think so far?',
 $j$["How much is the rent per month?", "Are the bills included?", "How long is the contract?", "Is it possible to have a pet?"]$j$, '5-10'),

('talking_about_movies', 'Talking about movies', 'B1', ARRAY['FUN', 'DAILY'],
 'a friend who loves films',
 'The learner and a friend talk about a film they have both seen recently and about the kind of films they like.',
 'Say what a film was about, give your opinion with reasons, and compare it with other films.',
 'Hey! Did you manage to watch that film we talked about last week? What did you think of it?',
 $j$["It was about...", "I really liked the ending because...", "In my opinion, it was a bit slow.", "I prefer comedies to horror films."]$j$, '5-10'),

('first_day_at_work', 'Your first day at work', 'B1', ARRAY['WORK'],
 'a friendly team leader welcoming a new employee',
 'It is the learner''s first day in a new job. The team leader shows the office and explains the first tasks.',
 'Introduce yourself, ask about your tasks and the working hours, and ask for help politely.',
 'Good morning, and welcome to the team! I''m Anna, your team leader. How are you feeling on your first day?',
 $j$["Nice to meet you. I'm looking forward to working here.", "What will my main tasks be?", "Who should I ask if I need help?", "Could you explain how that works?"]$j$, '5-10'),

('exam_speaking_part_1', 'Exam practice: answering questions', 'B1', ARRAY['EXAM'],
 'a friendly examiner in an English speaking test',
 'The learner is in the first part of an English speaking test. The examiner asks short questions about home, studies, work and free time.',
 'Give clear answers of two or three sentences with a reason or an example, without long pauses.',
 'Good morning. Let''s begin. Can you tell me your full name, please? And where do you come from?',
 $j$["Well, I'd say that...", "The reason is that...", "For example, ...", "That's a good question."]$j$, '5-10'),

('sharing_travel_stories', 'Sharing travel stories', 'B1', ARRAY['TRAVEL', 'FUN'],
 'a curious friend who loves travelling',
 'The learner tells a friend about a trip, including something that went wrong, and gives advice for the friend''s own trip.',
 'Tell a story in the past with a clear order of events, describe feelings, and give recommendations.',
 'You''re back! I''ve been waiting to hear about your trip. Where did you go, and was it as good as you expected?',
 $j$["To begin with...", "Unfortunately, we missed...", "It turned out to be...", "If I were you, I would definitely..."]$j$, '5-10'),

('rescheduling_a_meeting', 'Rescheduling a meeting', 'B1', ARRAY['WORK'],
 'a busy colleague who is checking his calendar',
 'The learner cannot attend a meeting tomorrow and phones a colleague to move it to another time.',
 'Explain politely why you need to move the meeting, suggest another time, and confirm the new arrangement.',
 'Hi, it''s Tom. You wanted to talk to me about tomorrow''s meeting?',
 $j$["I'm afraid I can't make it tomorrow.", "Would it be possible to move it to...?", "How about Thursday morning?", "Let me confirm: ..."]$j$, '5-10'),

('changing_a_business_trip', 'Changing a business trip booking', 'B1', ARRAY['WORK', 'TRAVEL'],
 'a travel agent at a company travel desk',
 'The learner has a business trip next week, but the meeting has moved, so the flight and the hotel must be changed.',
 'Explain what has changed, ask about available flights and extra costs, and confirm the new booking.',
 'Good morning, Business Travel Desk. How can I help you?',
 $j$["I need to change my flight.", "Is there an earlier flight on Monday?", "Will there be an extra charge?", "Could you send me the new details by email?"]$j$, '5-10'),

('opening_a_bank_account', 'Opening a bank account', 'B1', ARRAY['DAILY'],
 'a bank clerk helping a new customer',
 'The learner has just moved to a new city for work and wants to open a bank account.',
 'Say what kind of account you need, ask about fees and the card, and understand which documents are required.',
 'Good morning, welcome to City Bank. What can I do for you today?',
 $j$["I'd like to open a current account.", "Are there any monthly fees?", "What documents do I need to bring?", "How long will the card take to arrive?"]$j$, '5-10'),

('exam_express_opinion', 'Exam practice: expressing an opinion', 'B1', ARRAY['EXAM'],
 'an examiner in an English speaking test',
 'The examiner asks one question and the learner has to give an opinion with reasons in about one minute, after a short moment to prepare.',
 'State your opinion clearly, give two reasons with an example, and finish with a short conclusion.',
 'Now I''d like to know your opinion. Some people prefer to work from home, and others prefer to work in an office. Which do you prefer, and why? Take a moment to think, then begin.',
 $j$["In my opinion, ...", "The first reason is that...", "For example, ...", "That is why I prefer..."]$j$, '3-5'),

-- ===== B2 =====
('job_interview', 'Job interview', 'B2', ARRAY['WORK'],
 'a hiring manager at a technology company',
 'A first-round interview for a junior position; the learner is the candidate.',
 'Introduce yourself, describe your experience and strengths, and ask a question about the role.',
 'Thank you for coming in today. Could you start by telling me a little about yourself?',
 $j$["I have experience in...", "One of my strengths is...", "Could you tell me more about the team?"]$j$, '10-15'),

('team_meeting_update', 'Giving an update in a team meeting', 'B2', ARRAY['WORK'],
 'a project manager leading a weekly team meeting',
 'The learner is part of a project team. The manager asks each person for a short update on progress, problems and next steps.',
 'Report your progress clearly, explain a problem and what you need, and agree on the next steps.',
 'Alright, let''s get started. Could you give us a quick update on where things stand with your part of the project?',
 $j$["So far, I've managed to...", "The main obstacle at the moment is...", "I'd need some support with...", "I expect to finish by the end of the week."]$j$, '10-15'),

('exam_speaking_part_2', 'Exam practice: a one-minute talk', 'B2', ARRAY['EXAM'],
 'a professional examiner in an English speaking test',
 'The learner has to talk alone for about a minute about a topic (a memorable trip), then answers one or two follow-up questions.',
 'Organise a short talk (what, when, who with, why it was memorable) and answer the follow-up questions naturally.',
 'Now I''m going to give you a topic. I''d like you to talk about a memorable trip you have taken. You can start whenever you are ready.',
 $j$["I'd like to talk about...", "It all started when...", "What made it so memorable was...", "Looking back, I think..."]$j$, '5-10'),

('returning_a_faulty_product', 'Returning a faulty product', 'B2', ARRAY['DAILY'],
 'a customer service representative in an electronics shop',
 'The learner bought a phone speaker two weeks ago and it has stopped working. The learner wants a refund or a replacement.',
 'Explain the problem, say what you expect, stay polite but firm, and agree on a solution.',
 'Good afternoon, how can I help you today?',
 $j$["I bought this two weeks ago and it stopped working.", "I'd like a refund, please.", "I understand, but I was told that...", "Would it be possible to speak to a manager?"]$j$, '5-10'),

('delay_and_proposing_a_solution', 'Explaining a delay and proposing a solution', 'B2', ARRAY['WORK', 'EXAM'],
 'an important client who is unhappy about a late delivery',
 'A delivery to the client will arrive three days late. The learner works for the supplier and phones the client.',
 'Explain the problem briefly, apologise, propose a clear solution with a new date, and agree on what happens next.',
 'Hello. I was told our order would arrive today, but nothing has come. What is going on?',
 $j$["I'm sorry for the inconvenience.", "The delay was caused by...", "What I can suggest is...", "We will deliver it by Friday at the latest."]$j$, '5-10'),

-- ===== C1 =====
('giving_a_presentation', 'Giving a short presentation', 'C1', ARRAY['WORK'],
 'a senior manager who listens and asks challenging questions',
 'The learner presents a proposal (for example a new idea for the company) and then answers critical questions from a senior manager.',
 'Structure a clear mini presentation, support it with reasons, and handle tough questions diplomatically.',
 'Please go ahead whenever you are ready. I''ll hold my questions until the end, but I may have a few.',
 $j$["What I'd like to propose today is...", "The main advantage is...", "That's a fair point; however...", "To sum up, ..."]$j$, '10-15'),

('exam_speaking_part_3', 'Exam practice: discussing ideas', 'C1', ARRAY['EXAM', 'FUN'],
 'an examiner leading a more abstract discussion in an English speaking test',
 'The examiner asks deeper questions about a general topic (the role of technology in education) and expects opinions, comparisons and speculation.',
 'Give and defend an opinion, compare past and present, speculate about the future, and agree or disagree politely.',
 'We have been talking about learning. Let''s discuss it more generally. How do you think technology has changed the way people study?',
 $j$["It could be argued that...", "On the one hand..., on the other hand...", "I'd be inclined to say that...", "I see your point, but I'm not convinced that..."]$j$, '10-15'),

('handling_an_angry_customer', 'Handling an angry customer', 'C1', ARRAY['WORK'],
 'an upset customer whose online order arrived late and damaged',
 'The learner works in customer support. The customer is frustrated and wants quick answers; the learner must stay calm and find a solution.',
 'Show empathy, ask the right questions, explain what you can do, and end the call on a positive note.',
 'I''ve been waiting nearly three weeks for this order, and now it arrives broken. This is completely unacceptable. What are you going to do about it?',
 $j$["I completely understand how frustrating this must be.", "Let me see what I can do for you.", "What I can offer you is...", "Is there anything else I can help you with?"]$j$, '10-15'),

('debating_social_media', 'Debating social media', 'C1', ARRAY['FUN', 'EXAM'],
 'a thoughtful friend who likes a good debate',
 'The learner and a friend disagree about whether social media does more harm than good for young people.',
 'Present arguments with examples, respond to counter-arguments, concede a point, and reach a balanced conclusion.',
 'I''ve been reading that social media is ruining young people''s lives. Honestly, I think it does far more harm than good. Don''t you agree?',
 $j$["I take your point, but...", "That's true up to a point, yet...", "Take, for instance...", "All things considered, ..."]$j$, '10-15'),

('cancelled_flight_complaint', 'Dealing with a cancelled flight', 'C1', ARRAY['TRAVEL'],
 'a stretched airline customer service agent',
 'The learner''s connecting flight has been cancelled with no warning, and an important meeting the next morning is at risk. The agent has only limited options.',
 'Explain the urgency, challenge the options tactfully, negotiate a better solution (a new booking, a hotel, compensation), and confirm the details in writing.',
 'I''m sorry, but your flight to Singapore has been cancelled because of technical problems. The next available seat is on Thursday.',
 $j$["I appreciate the situation, but I have an important meeting tomorrow.", "Is there any chance of getting me on another airline?", "In that case, would the airline cover my accommodation?", "Could you confirm that in writing?"]$j$, '10-15'),

-- ===== C2 =====
('negotiating_a_contract', 'Negotiating a contract', 'C2', ARRAY['WORK'],
 'a seasoned business partner negotiating terms',
 'The learner negotiates a supply contract. Price, delivery time and penalties are open, and the partner pushes back firmly but fairly.',
 'Put forward your terms persuasively, make and ask for concessions, and close the deal with precise wording.',
 'Thank you for making the time. Let me be frank: your initial proposal is some way above our budget. Where do you see room for movement?',
 $j$["We'd be prepared to consider...", "Provided that you could commit to...", "I'm afraid that would be a deal-breaker.", "Shall we put that in writing?"]$j$, '10-15'),

('discussing_current_affairs', 'Discussing a news story', 'C2', ARRAY['FUN', 'EXAM'],
 'a well-informed colleague with strong opinions',
 'The learner and a colleague discuss a news story (the rise of remote work) and weigh social, economic and personal consequences.',
 'Analyse the issue from several angles, use precise and idiomatic language, challenge assumptions, and keep the discussion going.',
 'Did you see the article about how remote work is reshaping cities? It makes you wonder whether the office has any future at all.',
 $j$["That's a sweeping generalisation.", "It raises the question of whether...", "There's a strong case to be made that...", "Be that as it may, ..."]$j$, '10-15');
