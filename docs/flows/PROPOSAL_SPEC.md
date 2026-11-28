**KHOA CÔNG NGHỆ THÔNG TIN – TRƯỜNG ĐẠI HỌC KHOA HỌC TỰ NHIÊN**  
227 Nguyễn Văn Cừ, Phường 4, Quận 5, TP.HCM  
Điện thoại: (08) 38.354.266 – Fax: (08) 38.350.096  
Website: https://www.fit.hcmus.edu.vn

# **CSC13009 – Mobile Application Development: Proposal và đặc tả triển khai nội bộ Glueck – Hồ sơ và phối hợp chăm sóc gia đình**

## **I. Information**

**Group ID:** 3  
**Group name:** TAROSHIMAYA  

#### **Members:**

| ID | Student ID | Full name |
|---|---|---|
| 1 | 24120195 | Nguyễn Đình Trung Kiên |
| 2 | 24120129 | Đỗ Quỳnh |
| 3 | 24120136 | Trần Lê Xuân Tân |
| 4 | 24120243 | Nguyễn Thanh Hạ Uyên |
| 5 | 24120247 | Dương Thị Bích Diệp |

Glueck giúp mọi thành viên trong gia đình tổ chức thông tin sức khỏe, thuốc, lịch khám và công việc chăm sóc, kể cả khi người chăm sóc ở xa. Người dùng có thể liên hệ trực tiếp, chuẩn bị thông tin khẩn cấp và biết nguồn của các ghi nhận. Chế độ dễ dùng là lựa chọn về khả năng tiếp cận cho người lớn tuổi hoặc người tạm thời khó thao tác, không phải giới hạn đối tượng của sản phẩm.

Tài liệu dùng để nhóm họp và triển khai. Bản này tổ chức 25 luồng nghiệp vụ với 25 màn hình chức năng chính, chia thành năm gói, mỗi thành viên làm chủ trọn vẹn năm luồng (**100% một chủ sở hữu cho từng luồng, không cắt vụn hỗ trợ chéo giữa các gói** nhằm tối đa hóa thời gian làm việc độc lập và hạn chế dependency). Các phần nền tảng dùng chung (`T01`, `T02a`, `T02b`, `T03`) có chủ trì rõ ràng và không cộng vào số màn chức năng. Các màn, tab, nút và biến thể theo người dùng nằm trong luồng tương ứng; không dùng chúng để làm tăng số tính năng. Phân công dự kiến theo gói G1–G5 gắn liền với vai trò quản trị/kỹ thuật kiêm nhiệm (CI/CD & Release Lead, QA Automation & Data Lead, PM + QC Manual/UAT Lead, BE Lead + Security & BA Logic, FE Lead + Design System/UX); mỗi thành viên nhận một gói và chịu trách nhiệm toàn bộ màn hình, entity, repository, API cần có cùng kiểm thử của năm luồng mình làm chủ.

## **II. Project Introduction**

### **Vấn đề cần giải quyết**

Thông tin chăm sóc thường nằm ở đơn giấy, ảnh, sổ và tin nhắn khác nhau. Khi một gia đình cùng chăm trẻ, hỗ trợ người sau tai nạn hoặc theo dõi người lớn tuổi, họ khó xác định dữ liệu nào mới, ai đã làm việc gì và phần nào còn cần xác minh. Một giờ nhắc không chứng minh thuốc đã được uống; một cuộc gọi kết nối không chứng minh công việc đã hoàn thành. Glueck giữ những khái niệm này riêng và liên kết bằng hồ sơ, nguồn, người ghi và mốc thời gian.

Người tự quản lý hồ sơ cần tra thông tin của mình, còn người được chia sẻ chỉ cần phần phù hợp với nhiệm vụ. Người hỗ trợ ngoài gia đình cần thời gian và phạm vi rõ. Sản phẩm giải quyết sự phối hợp này bằng cùng một hệ thống hồ sơ, quyền, lịch và bàn giao; không làm các bộ thêm/sửa/xóa giống nhau chỉ khác tên đối tượng.

### **Tình huống sử dụng xuyên suốt**

- Người trẻ nhập đơn hoặc bill, đối chiếu tên thuốc với catalog, kiểm tra thông tin rồi chốt danh mục đang dùng. Bill mua không tự tạo lịch uống.
- Gia đình tạo lịch từ thông tin đã xác nhận, cùng theo dõi một lần thực hiện có nguồn; gửi lại hoặc hai người bấm không tạo kết quả và trừ tồn hai lần.
- Người chăm sóc ở nhà hoặc ở xa nhận việc trong cùng kế hoạch, gọi video khi có quyền và gửi bàn giao có dữ liệu nguồn.
- Khi người trẻ không tự trình bày được sau tai nạn, người thân đã được cấp quyền có thể mở thẻ thuốc/dị ứng có thời điểm để cung cấp cho nhân viên y tế.
- Trước lần khám, người dùng chọn khoảng dữ liệu, xem trước bản tổng hợp và gửi PDF. Sau khám lưu nguồn mới, không tự ghi đè mọi lịch đang chạy.
- Người lớn tuổi dùng cùng luồng qua chữ lớn, giọng nói tùy chọn và lối tắt ít lựa chọn; bài đọc có nguồn giúp việc sử dụng thường ngày gần gũi hơn.

### **Người dùng và phạm vi quyền**

| Vai trò | Việc có thể thực hiện | Giới hạn quan trọng |
|---|---|---|
| Người tự quản lý/chủ hồ sơ | Quản lý dữ liệu của mình, chuẩn bị thẻ và chọn chia sẻ. | Không coi quan hệ gia đình là bằng chứng đại diện cho người khác. |
| Người được chăm sóc | Xem, ghi và gọi theo khả năng/tài khoản; có thể tự dùng hoặc nhận hỗ trợ. | Hồ sơ không có tài khoản không tự nhận cuộc gọi. Cần tài khoản/đầu mối phù hợp. |
| Người chăm sóc trong gia đình | Nhận việc, ghi nguồn và bàn giao theo scope được cấp. | Không mặc định xem toàn bộ hồ sơ hoặc phần riêng. |
| Người hỗ trợ ngoài gia đình | Tham gia đợt/ca, liên hệ và bàn giao theo lời mời đích danh. | Vai trò không chứng nhận là y tá/điều dưỡng; hết đợt không còn quyền. |
| Chỉ xem | Đọc phần được chia sẻ. | Không ghi hoặc tự chia sẻ tiếp. |

## **III. Project Description & UVP**

### **Giá trị sản phẩm**

Glueck kết nối thông tin từ lúc nhập tới khi thực hiện và bàn giao. Người dùng không chỉ lưu dữ liệu mà còn đối chiếu nguồn, nhận biết điều chưa xác nhận, xử lý thay đổi và chia sẻ đúng phạm vi. Các luồng có tác động chéo được kiểm tra: đơn mới với lịch cũ, xác nhận với tồn kho, ca hỗ trợ với quyền và cuộc gọi, dữ liệu nguồn với độ mới của thẻ khẩn cấp.

### **Cách gom nhóm và lý do giữ luồng riêng**

| Nhóm thao tác trước đây | Luồng mới | Nghiệp vụ khác biệt được giữ |
|---|---|---|
| Tài khoản/hồ sơ/tài liệu/tiền sử/timeline | C01 và nền T01 | Một nguồn hồ sơ có bằng chứng và revision, không một màn tương tự cho từng độ tuổi. |
| Nhập tay, OCR đơn, nhận diện bill, danh mục đang dùng | C03 | Cùng nháp/xác nhận; schema đơn và bill khác nhau vì liều dùng khác số lượng mua. |
| Lập lịch, nhắc, xác nhận, tổng ngày | C04 và nền T02a/T02b | Một vòng đời occurrence có nguồn; engine nhắc cục bộ (`T02a`) và định tuyến push (`T02b`) là hạ tầng dùng lại. |
| Gọi video, incoming, điều khiển, log/gọi lại | C11 và C25 | C25 giữ kênh/tin/media bất đồng bộ; C11 giữ media call 1–1 và kết quả. Kênh gia đình và chăm sóc dùng chung engine, quyền theo loại kênh. |
| Việc người nhà và việc người hỗ trợ | C09, cùng C10 khi có đợt | Cùng task/handoff; chỉ ca đợt/quyền tạm thời có quy tắc riêng. |
| Theo dõi theo tuổi/đối tượng | C07 và C08 | C07 ghi nhận chung; C08 có mốc thai kỳ và bảng WHO thật sự khác nghiệp vụ, dùng lại lịch/quyền/tài liệu. |
| Nói, nghe và chatbot | C14 | Một đường yêu cầu $\rightarrow$ đề nghị action $\rightarrow$ xác nhận $\rightarrow$ API nghiệp vụ. |

### **Phạm vi chính và phần mở rộng**

Phạm vi chính là 25 luồng dưới mục IV, với dữ liệu giả lập và giới hạn demo nêu trong từng luồng. Một luồng có thể gồm nhiều màn và nhiều task. Đề xuất được triển khai theo mốc đầu ra, chỉ ghi hoàn thành khi có kiểm thử và bằng chứng; tài liệu không khẳng định app đã được xây dựng hoặc đã đủ điều kiện phát hành.

- Video chốt 1–1, hai chiều, không ghi âm/video, có quyền và backend token/revoke thật. Không bảo đảm incoming khi force-stop hoặc mọi dạng khóa máy.
- Thuốc chốt nhập tay, đơn/bill in rõ, đối chiếu danh mục và người dùng xác nhận. Không hứa nhận mọi chữ viết tay hoặc tự suy liều.
- AI chốt các action giới hạn, mô hình có sẵn qua gateway và giới hạn chi phí. Không cần tự train model nền hoặc dùng catalog như một bộ ảnh huấn luyện.
- Hỗ trợ từ xa chốt lời mời, nhiệm vụ, lịch và bàn giao; tìm người công khai, giá/thanh toán, xác minh nghề và tranh chấp dịch vụ là mở rộng.
- Public QR/link mở thẻ y tế, Health Connect, ảnh cột mốc, sao lưu note, đếm bước nền liên tục và tự phát giọng khi app đóng là mở rộng ngoài cam kết.

Kho thuốc gia đình C05 và widget gọn ở C13 thuộc phạm vi chính. Chín luồng C17–C25 được mô tả với giới hạn demo để đủ năm màn chức năng lớn cho mỗi người; chúng bổ sung xử lý nghiệp vụ, không tăng số bằng cách tách nút hoặc tạo bộ màn theo tuổi. Riêng sổ tiêm chuyển hẳn nguồn từ C08 sang C21 (thuộc G2) để không tính trùng.

Liên lạc trong app gồm C25 kênh gia đình/1–1/chăm sóc (thuộc G3) và C11 gọi video 1–1 (thuộc G1). C24 bổ sung vị trí trên bản đồ (thuộc G5); C19 giữ bộ offline (thuộc G1). Ba loại kênh không cộng thành ba luồng. Xung đột dữ liệu thuộc T03 và màn miền, không tính là màn chức năng độc lập.

Mỗi luồng phải có đầu vào, xử lý ngoài CRUD, trạng thái, ranh giới dữ liệu và bằng chứng nghiệm thu trên Android. Mã S01–S25 là màn chức năng chính để đối chiếu phân công; màn nhập/sửa/xem chi tiết, dialog và widget không được cộng thêm vào con số 25. Một màn chính có thể dẫn tới nhiều màn con trong cùng hành trình.

### **Căn cứ khả thi và phần còn phải kiểm chứng**

| Thành phần | Bằng chứng hiện có | Việc nhóm phải làm trước khi chốt demo |
|---|---|---|
| Danh mục DAV | Đã có 55.030 ID, SQLite và chỉ mục tìm kiếm; đã kiểm tra đủ hàng/không trùng ID. | Import đúng schema app, đo tìm kiếm trên máy đích và rà trường thiếu/điều kiện dùng dữ liệu. |
| Camera/OCR/biểu đồ/PDF | Có API Android, ML Kit và dữ liệu WHO chính thức [6,7]. | Tích hợp, gán nhãn bộ ảnh thử và kiểm tra trường hợp sai, font/biểu đồ. |
| Nhắc/đồng bộ/quyền | Có AlarmManager/WorkManager, Room, Firebase và transaction [8,12,16,18]. | Kiểm thử cạnh tranh, Doze/reboot, quyền bị tắt và không tin cache quyền. |
| RTC | Có LiveKit Android SDK và server token, Core-Telecom/FGS [24–27]. | Thử hai máy/mạng thật, vòng đời và ngắt participant khi thu hồi; hiện chưa có bằng chứng app gọi được. |
| Trợ lý AI | Có cơ chế function calling, SpeechRecognizer và TTS [9,10,28]. | Thử tiếng Việt, allowlist/consent, timeout/chi phí, xác nhận hành động và context reset. |

Bằng chứng SDK tồn tại không đồng nghĩa tích hợp đã xong. Nhóm chốt một máy/API Android mục tiêu và thêm một máy đối chiếu; khóa phiên bản SDK sau thử nghiệm. Nếu một mục rủi ro chưa đạt thì ghi chưa đạt, không dùng UI tĩnh hoặc mở app khác để thay bằng chứng của chức năng đã cam kết.

### **Kiến trúc và quy tắc chung**

Android dùng Kotlin, Compose, MVVM, Hilt, Navigation và Coroutines/Flow. Room là nguồn hiển thị; entity và SyncOperation cùng transaction. Firebase Auth xác thực, Firestore lưu dữ liệu nghiệp vụ, Storage giữ tệp có quyền, API/Functions kiểm tra quyền/revision và FCM báo mã sự kiện. RTC media qua dịch vụ RTC; AI qua gateway máy chủ. Các key bí mật không nằm trong APK hoặc log.

Chỉ chủ hồ sơ có phiên hợp lệ được ghi ngoại tuyến phần được phép đã lưu. Người được chia sẻ cần xác minh online, đặc biệt ca, quyền và cuộc gọi. Request cuối phải kiểm tra lại scope, giờ máy chủ, version và requestId. Biểu mẫu đã mở hoặc role client không đủ để cho phép ghi. Khi nguồn thay đổi, snapshot/preview phải nhận biết cũ và cho rà lại.

### **Quy tắc y tế và dữ liệu cá nhân**

App tổ chức thông tin người dùng cung cấp, không chẩn đoán, kê đơn hoặc hướng dẫn điều trị từ xa. Không suy đã uống từ lịch/gọi/AI; không suy chưa khai báo thành không có. Người nhà cung cấp thông tin cho nhân viên y tế, người có chuyên môn quyết định xử trí. Không trì hoãn liên hệ hỗ trợ y tế để thao tác app.

Trước dùng dữ liệu thật/phát hành cần đánh giá chủ thể và đồng ý, mục đích, bên nhận dữ liệu AI/RTC, thời hạn lưu/xóa, sự cố và trách nhiệm vận hành. Đối chiếu quy định dữ liệu cá nhân, điều kiện chuyên môn nếu có khám chữa bệnh và chính sách phát hành [19–21]. Đây chưa là kết luận tuân thủ. Tệp đã xuất ra ngoài hoặc thông tin đã công khai có giới hạn thu hồi phải giải thích cho người dùng.

## **IV. Features**

### **A. Danh mục toàn bộ luồng trước phân công**

| Mã | Luồng nghiệp vụ | Đầu ra chính |
|---|---|---|
| C01 | Hồ sơ sức khỏe liên kết và kho bằng chứng | Một hồ sơ liên kết thông tin cơ bản, tiền sử do người dùng khai báo, tài liệu và dòng thời gian có nguồn. Người dùng mở được bằng chứng của một thông tin và thấy ai ghi hoặc sửa; không phải những danh sách CRUD rời nhau cho từng độ tuổi. |
| C02 | Chia sẻ hồ sơ theo mục đích và thời hạn | Lời mời, đồng ý chia sẻ, phạm vi thao tác, đầu mối liên hệ và thu hồi được thiết kế trong một vòng đời. Quyền thay đổi theo hồ sơ, nhiệm vụ và đợt hỗ trợ; quyền được gọi điện/video tách khỏi quyền đọc dữ liệu sức khỏe. |
| C03 | Nhập thuốc đa nguồn và đối chiếu danh mục DAV | Nhập tay, quét đơn và quét bill cùng tạo bản nháp có nguồn, đi qua tìm ứng viên và xác nhận. Nhập tay có gợi ý; OCR được đối chiếu bằng tên, hàm lượng, dạng và nhà sản xuất, không chỉ lấy chuỗi tên gần nhất. |
| C04 | Điều phối đợt dùng thuốc và xác nhận từng lần | Lịch dự kiến, lần cần thực hiện, phản hồi và nguồn ghi nhận là một vòng đời có đối soát. Nhắc, thao tác trong app và câu nói với AI cùng dùng một thẻ xác nhận; có sửa sai bằng bản điều chỉnh được lưu dấu. |
| C05 | Kho thuốc gia đình và quản lý cấp phát theo lô | Một kho dùng chung có vị trí cất, lô, hạn dùng và sổ nhập xuất. Thuốc mua được đối soát trước nhập; lấy cho từng người, hoàn trả và sửa sai đều có chứng từ. Quyền xem kho không tự cấp quyền xem hồ sơ sức khỏe của người nhận. |
| C06 | Hành trình khám và bộ thông tin mang theo | Trước, trong và sau một lần khám được liên kết: lịch, người đi cùng, câu hỏi, checklist, bản tổng hợp và kết quả. Bản gửi đi có phạm vi và ngày tạo, mở được nguồn, không chỉ là một màn lưu lịch hoặc ghi kết quả. |
| C07 | Nhật ký sức khỏe và đối chiếu diễn biến | Các số đo, triệu chứng, sinh hoạt và bước chân dùng chung hệ thống bản ghi có đơn vị/nguồn. Người dùng đối chiếu chúng trên một trục thời gian, chọn khoảng tổng hợp và liên kết các mốc thuốc hoặc khám mà không suy quan hệ nguyên nhân. |
| C08 | Mốc chăm sóc mẹ bé và tăng trưởng có tham chiếu | Các nghiệp vụ có quy tắc riêng được giữ trong một luồng giai đoạn: thai kỳ theo mốc người dùng nhập, liên kết hồ sơ sau sinh, nhật ký bé và đường WHO. Lịch hẹn, tài liệu, quyền và bàn giao dùng lại hệ thống chung. |
| C09 | Kế hoạch chăm sóc cộng tác và bàn giao theo nguồn | Một cơ chế giao việc dùng cho người nhà lẫn người hỗ trợ từ xa, có người phụ trách, kết quả, lần liên hệ và xác nhận nhận bàn giao. Kết quả tự khai báo và chứng cứ hệ thống được ghi khác nhau. |
| C10 | Tổ chức đợt hỗ trợ từ xa và phân ca | Mời người ngoài gia đình theo đích danh, thương lượng công việc/khung giờ bằng đề xuất có phiên bản, kiểm tra trùng ca xuyên gia đình và kết thúc quyền theo đợt. Công việc/bàn giao dùng C09, không tạo bản sao theo vai trò. |
| C11 | Gọi video âm thanh hai chiều gắn ngữ cảnh chăm sóc | Media, cuộc gọi đến, nhận/từ chối/hủy/bận/nhỡ, chuyển audio-only, reconnect và lịch sử là một chức năng liên lạc hoàn chỉnh. Người được chăm sóc và người chăm sóc đều có thể khởi tạo theo quyền. |
| C12 | Thẻ thông tin khẩn cấp và bản chia sẻ tối thiểu | Tạo bản thông tin ngắn có thuốc hiện hành, lần dùng đã ghi, dị ứng, đầu mối và độ mới của nguồn. Khi nguồn đổi, thẻ nhắc rà lại; người dùng chọn trường để trình bày/chia sẻ thay vì gửi nguyên hồ sơ. |
| C13 | Điều hành gia đình theo ngữ cảnh và widget dễ dùng | Một hàng đợi việc xuyên hồ sơ có quy tắc ưu tiên giải thích được, đưa người dùng tới đúng lần thực hiện và giữ nguyên trạng thái nghiệp vụ. Cùng nguồn có chế độ dễ dùng, hướng dẫn từng bước và widget màn hình chính; các biến thể không được tính thành luồng mới. |
| C14 | Trợ lý tiếng Việt và hành động được xác nhận | Giọng nói, hội thoại và action registry cùng dẫn tới chức năng thật của app. Trợ lý giúp xem lịch, mở bài, hướng dẫn dùng và đề nghị xác nhận đúng lần thuốc; tách lời nói khỏi quyền thực thi. |
| C15 | Bài đọc có nguồn và trải nghiệm nghe đọc | Một luồng chọn chủ đề, gợi ý có lý do, tóm tắt theo nguồn, đọc/nghe, lưu và phản hồi. Phù hợp cả gia đình, có bộ lọc sở thích; không mặc định cá nhân hóa từ bệnh nền. |
| C16 | Không gian riêng tư và vòng đời dữ liệu cá nhân | Ghi chú riêng khóa sinh trắc, lựa chọn gửi AI, xóa dữ liệu và dọn phiên được thiết kế cùng vòng đời. Người dùng biết phần nào chỉ trên máy, phần nào đã chia sẻ và giới hạn thu hồi. |
| C17 | Đối chiếu đơn mới và chuyển tiếp lịch thuốc | So sánh nguồn đơn mới với danh mục/lịch hiện hành, để người dùng đánh dấu giữ, thay đổi, dừng hoặc chưa rõ. Kết quả tạo một bản chuyển tiếp có kiểm tra phiên bản; lịch cũ không bị ghi đè từ OCR. |
| C18 | Yêu cầu trợ giúp và xác nhận người nhận trách nhiệm | Một yêu cầu phát sinh được chuyển tới danh sách người liên hệ đã chọn, có người nhận trách nhiệm, thời hạn phản hồi và kết quả. C18 xử lý việc cần người hỗ trợ lúc này; C09 tiếp tục quản lý kế hoạch chăm sóc đã giao. |
| C19 | Chuẩn bị bộ hồ sơ mang theo ngoại tuyến | Chọn hồ sơ của mình, tải tài liệu có tiến độ/checksum/mã hóa, xử lý thiếu tệp và mở bộ offline có nhãn ngày nguồn. G1 sở hữu. |
| C20 | Mục tiêu sinh hoạt và đánh giá tiến độ theo giai đoạn | Người dùng đặt mục tiêu định lượng do mình chọn, liên kết bằng chứng ghi nhận và xem tiến độ theo tuần. C20 có phép tổng hợp/phiên bản mục tiêu; C07 giữ bản đo, C09 giữ việc giao cho người khác. |
| C21 | Sổ tiêm chủng và đối soát lịch sử thực hiện | Một sổ chứng từ dùng cho mọi độ tuổi, đối chiếu mũi đã ghi với kế hoạch do người dùng cung cấp. Nhắc hẹn, chứng nhận đã thực hiện, hoãn và sửa sai có nguồn riêng; không lấy một lịch hẹn làm bằng chứng đã tiêm. G2 sở hữu. |
| C22 | Đặt mượn và bàn giao thiết bị chăm sóc dùng chung | Thiết bị tái sử dụng có lịch đặt, tình trạng và lần bàn giao, khác thuốc tiêu hao ở C05. Mỗi lần mượn/hoàn trả gắn người giữ và bằng chứng, tránh hai người cùng nhận một thiết bị vào một khoảng giờ. |
| C23 | Xử lý vắng ca và chuyển giao người hỗ trợ | Sau khi một lịch hỗ trợ đã có hiệu lực, việc vắng/đổi người được xử lý bằng hồ sơ thay ca, chấp nhận và bàn giao. C10 sở hữu lịch gốc; C23 giải quyết ngoại lệ, không sao chép màn thêm/sửa ca. |
| C24 | Chia sẻ vị trí có thời hạn và tìm nhau trên bản đồ | Gửi điểm một lần hoặc bật chia sẻ 15/30/60 phút; xem bản đồ trong app, thời điểm/độ chính xác, dừng và mở Google Maps. G5 sở hữu. |
| C25 | Kênh trò chuyện gia đình và chăm sóc trong ứng dụng | Kênh gia đình, 1–1 và chăm sóc dùng chung engine; chữ, ảnh, video ngắn, thoại, ngữ cảnh, vị trí; gọi video trong app qua C11. G3 sở hữu. |

Đặc tả dưới đây là nguồn cho backlog. Các mã C không gắn cứng với tên người để có thể điều chỉnh; mã task giữ theo luồng. Các phần nền `T01`, `T02a`, `T02b`, `T03` được mô tả sau phần phân công và không tính như một bộ chức năng người dùng để tăng số lượng.

### **A0. Màn hình chức năng chính và thao tác người dùng**

Mỗi luồng C01–C25 phải có một màn hình chính S01–S25 để người dùng nhìn thấy dữ liệu, thực hiện tác vụ và nhận kết quả. Mỗi thành viên sở hữu năm màn chức năng chính, cùng các màn con cần thiết để hoàn thành hành trình. Một sơ đồ luồng, API, dịch vụ chạy nền hoặc biểu tượng trạng thái không được tính thay một màn chức năng. Màn nhập/sửa/xem chi tiết và widget nằm trong luồng tương ứng, không cộng thêm vào con số 25.

| Màn và chủ gói | Tên màn và thành phần hiển thị | Thao tác và kết quả nhìn thấy |
|---|---|---|
| S01 / G1 | **Hồ sơ và dòng thời gian** – Bộ chọn thành viên; thẻ tiền sử có nguồn; danh sách tài liệu; dòng thời gian; bộ lọc ngày/loại; lịch sử sửa. | Chọn hồ sơ, lọc sự kiện và chạm mở ảnh hoặc bản nguồn; bổ sung thông tin có nguồn. Màn hiển thị đúng người, ai đã ghi, bản đang dùng và nội dung thay đổi. |
| S02 / G4 | **Chia sẻ hồ sơ và quản lý quyền** – Danh sách người được chia sẻ; nút Mời; nhóm quyền xem/ghi/gọi; thời hạn; lời mời đến; nhật ký cấp và thu hồi. | Tạo hoặc nhận lời mời, chọn dữ liệu/hành động được phép, đặt hạn và thu hồi. Người dùng nhìn thấy từng người được xem gì và quyền đang chờ, có hiệu lực hay đã hết. |
| S03 / G2 | **Nhập và đối chiếu thuốc** – Chọn Nhập tay/Đơn/Bill; camera hoặc ảnh; chữ OCR cạnh ảnh gốc; ứng viên thuốc; trường thiếu; nút xác nhận từng dòng. | Quét hoặc gõ tên, sửa chữ sai, chọn biến thể và xác nhận. Màn trả bản nháp/đơn hoặc bill đã rà với các dòng chưa rõ còn được đánh dấu, không tự thêm lịch từ bill. |
| S04 / G2 | **Thuốc hôm nay** – Dòng thời gian các lần thuốc; tên hồ sơ; giờ; nguồn chỉ dẫn; Đã uống/Hoãn; trạng thái đồng bộ; sửa kết quả có lý do. | Mở đúng lần thuốc, kiểm tra rồi xác nhận hoặc hoãn. Thẻ đổi sang kết quả đã ghi, giờ nhắc mới hoặc chờ đồng bộ; người dùng xem được lịch sử và người xác nhận. |
| S05 / G2 | **Kho thuốc gia đình** – Danh sách theo vị trí/lô; tồn và đơn vị; hạn dùng; cảnh báo; Nhập/Lấy ra/Chuyển chỗ/Kiểm kê; sổ giao dịch. | Đối soát bill để nhập, chọn lô lấy ra hoặc chuyển vị trí, nhập số kiểm kê và lý do điều chỉnh. Màn cập nhật tồn, vị trí, hạn và chứng từ; lượng chờ đối soát có nhãn riêng. |
| S06 / G3 | **Chuẩn bị và ghi kết quả khám** – Lịch hẹn; người đi cùng; checklist/câu hỏi; chọn khoảng dữ liệu; bản xem trước; Xuất PDF; tài liệu và kết quả sau khám. | Chọn lần khám, chuẩn bị thông tin, bỏ phần không muốn gửi và xem PDF trước chia sẻ. Sau khám lưu nguồn mới; màn thể hiện lịch, bản tổng hợp và kết quả liên kết cùng một lần khám. |
| S07 / G3 | **Sức khỏe theo thời gian** – Bộ chọn chỉ số/triệu chứng; form có đơn vị; biểu đồ; mốc thuốc/khám; ngưỡng tự nhập; bắt đầu/kết thúc phiên bước. | Ghi số đo hoặc mở phiên bước, lọc ngày và chạm điểm biểu đồ để xem nguồn. Màn cho thấy diễn biến, khoảng thiếu dữ liệu và sự kiện vượt ngưỡng đã cấu hình, không đưa chẩn đoán. |
| S08 / G3 | **Hành trình mẹ bé** – Chọn giai đoạn; ngày dự sinh có nguồn; mốc/checklist; liên kết hồ sơ bé; nhật ký ăn/ngủ; biểu đồ WHO; lối mở sổ tiêm. | Cập nhật mốc, liên kết hồ sơ sau sinh, ghi chăm bé và nhập số đo. Màn hiển thị giai đoạn, tổng hợp trong ngày và đường tham chiếu phù hợp; dữ liệu ngoài miền được ghi rõ. |
| S09 / G4 | **Việc chăm sóc và bàn giao** – Bảng việc theo người/giờ; người phụ trách; Nhận việc; tiến độ; nháp bàn giao; nguồn được chọn; Gửi/Đã nhận; ghi bổ sung. | Nhận và cập nhật việc, chọn dữ liệu gửi bàn giao, người tiếp ca chủ động xác nhận đã nhận. Hai bên nhìn thấy việc còn chờ, bản bàn giao đã gửi và nội dung bổ sung theo thời gian. |
| S10 / G4 | **Đợt hỗ trợ và lịch ca** – Danh sách đợt; đề xuất và bản thay đổi; người tham gia; công việc/phạm vi dữ liệu; lịch ca; Chấp nhận/Đề xuất lại/Kết thúc. | Hai bên trao đổi và chốt cùng bản đề xuất, chọn ca hoặc thay đổi theo quy trình. Màn cho thấy điều đã thống nhất, ca đã nhận, ca chồng giờ bị từ chối và thời hạn hỗ trợ. |
| S11 / G1 | **Cuộc gọi hai chiều** – Màn gọi đến/đi; tên người; hình hai bên; Nhận/Từ chối/Kết thúc; mic/camera/loa; đổi camera; trạng thái kết nối. | Gọi hoặc nhận, trò chuyện qua video/âm thanh, đổi chế độ rồi kết thúc. Màn hiển thị media thật, thời gian và kết quả cuộc gọi; mất mạng hiện đang nối lại hoặc đã kết thúc. |
| S12 / G5 | **Thẻ thông tin khẩn cấp** – Thuốc hiện hành; lần dùng đã ghi; dị ứng đã khai báo; liên hệ; nguồn/ngày rà; chọn trường; chế độ trình bày; bản PDF ngắn. | Rà dữ liệu, chọn phần sẽ trình bày, mở nguồn và chủ động xuất bản ngắn. Người xem thấy một thẻ dễ đọc, nhãn chưa khai báo/cần rà lại và thời điểm thông tin, không chỉ nút gọi. |
| S13 / G5 | **Hôm nay và cấu hình widget** – Bộ chọn hồ sơ; hàng đợi việc có lý do ưu tiên; lọc; thẻ tác vụ; chữ lớn/lối tắt; xem trước và cấu hình từng widget. | Lọc việc, mở đúng tác vụ, đổi chế độ dễ dùng và cấu hình widget. Màn home đổi theo hồ sơ; widget hiện giờ thuốc/việc kế tiếp, thời điểm cập nhật và nút mở liên hệ theo lựa chọn. |
| S14 / G5 | **Trợ lý tiếng Việt** – Khung hội thoại; Nói/Dừng; bản chữ sửa được; Nghe/Dừng đọc; gợi ý; thẻ hành động có đúng hồ sơ/mục tiêu; Xác nhận/Hủy. | Hỏi bằng chữ hoặc giọng nói, sửa phần nghe sai và rà thẻ đề nghị trước xác nhận. Màn hiển thị câu trả lời, tác vụ được mở hoặc kết quả thật từ app; AI lỗi vẫn có nút thao tác. |
| S15 / G5 | **Bài đọc và nghe đọc** – Chủ đề; danh sách bài có nguồn/ngày; lý do gợi ý; trang đọc chữ lớn; bản tóm tắt có nhãn; Nghe/Lưu/Ẩn/Mở nguồn. | Chọn chủ đề, đọc/nghe, lưu và phản hồi. Người dùng thấy danh sách điều chỉnh theo sở thích, mở lại đúng vị trí và phân biệt được bài gốc, trích đoạn cùng phần tóm tắt. |
| S16 / G1 | **Không gian riêng tư** – Màn khóa sinh trắc; ghi chú riêng; trạng thái khóa; lựa chọn gửi AI; quản lý dữ liệu tài khoản; yêu cầu xóa và kết quả xử lý. | Xác thực để đọc/ghi chú, khóa lại, đổi lựa chọn dữ liệu hoặc yêu cầu dọn dữ liệu. Màn hiển thị ghi chú khi được mở khóa và tiến độ/kết quả thao tác riêng tư, không chỉ cài đặt kỹ thuật. |
| S17 / G2 | **Đối chiếu sau tái khám** – Hai cột đơn/lịch cũ và mới; dòng chưa ghép; Giữ/Đổi/Dừng/Chưa rõ; nguồn; hiệu lực; xem trước ảnh hưởng; Áp dụng. | Rà từng dòng theo nguồn đã có, chọn hiệu lực và chốt thay đổi. Màn cho thấy lịch nào giữ/đổi, mục còn cần hỏi lại và trạng thái đối soát nhắc; lịch sử đã ghi được giữ. |
| S18 / G1 | **Tôi cần hỗ trợ** – Chọn lý do và người nhận; thông tin sẽ gửi; nút Gửi; trạng thái từng người; Nhận trách nhiệm; Gọi; Hủy/Kết thúc. | Gửi yêu cầu, người nhận chủ động nhận trách nhiệm, hai bên liên hệ và cập nhật kết quả. Màn thể hiện chưa gửi, chưa ai nhận hoặc người nhận chính; không coi push là đã có người giúp. |
| S19 / G1 | **Hồ sơ mang theo** – Chọn dữ liệu/dung lượng; tải từng phần; thiếu tệp; mở offline; cập nhật/xóa; ngày nguồn. | Chọn, tải, xử lý lỗi rồi mở tài liệu đã mã hóa khi mất mạng; thấy bộ chưa đủ/sẵn sàng/cũ. |
| S20 / G3 | **Mục tiêu và tiến độ** – Mục tiêu tự nhập; giai đoạn/đơn vị; đường tiến độ; ngày thiếu dữ liệu; bằng chứng; xem trước khi đổi; Tạm dừng/Kết thúc. | Đặt mục tiêu, chọn giai đoạn, mở bằng chứng và đổi mục tiêu tương lai. Màn hiện tiến độ theo dữ liệu đã ghi, phần thiếu và lịch sử mục tiêu; không tự tạo chỉ định điều trị. |
| S21 / G2 | **Sổ tiêm chủng** – Dòng thời gian mũi đã khai báo; ảnh chứng từ; hẹn theo nguồn; mục nghi trùng; đối chiếu; Hoãn; ghi nhận đã thực hiện. | Nhập chứng từ, xử lý nghi trùng, đặt/hoãn hẹn theo nguồn rồi liên kết ghi nhận thực hiện. Màn phân biệt rõ hẹn dự kiến và bản ghi đã thực hiện, cho mở giấy tờ đi kèm. |
| S22 / G4 | **Thiết bị đang ở đâu** – Danh sách thiết bị/người giữ/tình trạng; lịch khả dụng; Đặt mượn; quét QR/nhập mã; Nhận/Trả; ảnh tình trạng. | Chọn khung mượn, xác nhận đúng thiết bị, ghi bàn giao và trả. Màn cho biết ai đang giữ, khi nào dự kiến trả, chỗ đặt bị trùng và thiết bị đang cần kiểm tra. |
| S23 / G4 | **Ca cần người thay** – Ca bị ảnh hưởng; lý do; danh sách người đã được mời; đề nghị; nhận/từ chối; xem trước người/giờ/quyền/việc; Chốt thay. | Đề nghị người thay, rà người nhận lời và chốt chuyển giao. Màn hiển thị người giữ ca mới, phần còn chờ bàn giao hoặc ca chưa tìm được người; việc/quyền đổi có dấu vết. |
| S24 / G5 | **Bản đồ gia đình và người chăm sóc** – Bản đồ marker/độ chính xác/giờ; người nhận; thời hạn; điểm hẹn; Dừng; Nhắn/Gọi; Google Maps. | Chủ động gửi điểm hoặc bật phiên; người nhận xem vị trí được cấp, mở chỉ đường; hết hạn/thu hồi khóa phiên, điểm cũ có nhãn. |
| S25 / G3 | **Kênh trò chuyện** – Danh sách kênh; tin/reply; media/voice; chưa đọc; thành viên; thẻ vị trí/tài liệu; gọi thoại/video. | Gửi tin và media có trạng thái, xem thẻ vị trí, chọn người để gọi 1–1 ngay trong app và quay lại kênh; không tự cấp quyền hồ sơ. |

### **A1. Đặc tả chi tiết**

#### **C01 Hồ sơ sức khỏe liên kết và kho bằng chứng**

**Màn hình chính.** S01 Hồ sơ và dòng thời gian. Route `profiles/{profileId}`. Chủ gói G1.

**Điểm nâng cấp.** Một hồ sơ liên kết thông tin cơ bản, tiền sử do người dùng khai báo, tài liệu và dòng thời gian có nguồn. Người dùng mở được bằng chứng của một thông tin và thấy ai ghi hoặc sửa; không phải những danh sách CRUD rời nhau cho từng độ tuổi.

**Tình huống cụ thể.** Người con cần tìm ảnh đơn của em trai và xác định thông tin dị ứng được ghi từ lúc nào. Người dùng chọn đúng hồ sơ, lọc dòng thời gian, mở sự kiện và ảnh nguồn; một bản sửa không làm mất dấu nội dung trước đó.

**Màn hình và thành phần.** Danh sách hồ sơ, trang hồ sơ, tab dòng thời gian/tài liệu/tiền sử, bộ lọc ngày và nguồn, xem ảnh, trạng thái tải và lịch sử sửa. Dùng cùng màn cho mọi độ tuổi; trường đặc thù do luồng chuyên biệt cung cấp.

**Thao tác và kết quả nhìn thấy.** Chọn hồ sơ, lọc sự kiện và chạm mở ảnh hoặc bản nguồn; bổ sung thông tin có nguồn. Màn hiển thị đúng người, ai đã ghi, bản đang dùng và nội dung thay đổi.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Tạo hoặc chọn hồ sơ, hiển thị tên và thông tin nhận biết xuyên suốt tác vụ.
- **Bước 2.** Chụp/chọn tài liệu, đặt loại và gắn vào một đơn, lần khám hoặc sự kiện; bản chưa tải xong có nhãn chờ.
- **Bước 3.** Ghi thông tin cùng nguồn, người khai báo và thời điểm; không mặc định đã được nhân viên y tế xác minh.
- **Bước 4.** Mở dòng thời gian tổng hợp từ các miền dữ liệu, chạm để mở bản nguồn còn quyền.
- **Bước 5.** Khi sửa, lưu revision và lịch sử thay đổi cần thiết; bản xung đột đi qua bộ xử lý đồng bộ.
- **Bước 6.** Thu hồi quyền hoặc đổi tài khoản làm khóa nội dung đang mở và dọn tệp tạm liên quan.

**Trạng thái và xử lý lỗi.** Hồ sơ đang dùng, lưu trữ, thiếu quyền và chưa có dữ liệu phải phân biệt. Tài liệu có chờ tải, đang tải, lỗi và đã liên kết. Tệp retry dùng ID ổn định; xóa liên kết không xóa nhầm tệp còn được nơi khác dùng. Truy vấn timeline phải lọc quyền cả nội dung lẫn bản nguồn, tránh lộ thông tin trong phần xem trước.

**Dữ liệu và ranh giới API.** Sở hữu `Profile`, `HealthHistory`, `MedicalDocument` và `DocumentLink`; `TimelineItem` chỉ giữ `sourceType`/`sourceId`, thời gian và nội dung được phép. Auth là nền `T01`; sự kiện thuốc, sức khỏe và chăm sóc do chủ dữ liệu cung cấp. API đầu ra: `Profile API`, `Document API` và `Timeline API`.

**Kỹ thuật Android:** Compose, Navigation với mã hồ sơ/sự kiện, Room quan hệ và Flow, Paging cho timeline, CameraX/Photo Picker, WorkManager tải tệp có mã cố định. Tệp cục bộ nhạy cảm mã hóa bằng khóa Keystore; Firebase Storage kiểm tra quyền khi tải/mở. Tệp chia sẻ truy cập bằng SDK có Auth hoặc endpoint kiểm quyền; không phát URL bearer tải vĩnh viễn cho dữ liệu nhạy cảm. Request mới phải kiểm grant hiện hành; phần đã tải không thể hứa thu hồi từ máy khác.

**Task triển khai.** Chủ gói G1 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C01-T01.** Tách Account khỏi Profile và chốt ID, nguồn, revision với nhóm.
- **C01-T02.** Làm hồ sơ, bộ chọn dùng chung và form tiền sử có nguồn.
- **C01-T03.** Làm chụp/chọn ảnh, upload retry và liên kết tệp theo entity.
- **C01-T04.** Xây Timeline API và adapter sự kiện từ các miền khác.
- **C01-T05.** Làm xem nguồn, lịch sử thay đổi và trạng thái dữ liệu thiếu.
- **C01-T06.** Kiểm tra thu hồi quyền, đổi hồ sơ và dọn tệp tạm.

**Giới hạn và mở rộng.** Đây là thông tin cá nhân do người dùng lưu, chưa kết nối bệnh án điện tử của bệnh viện. Nhận diện tài liệu tự động từ mọi chữ viết tay và phân tích nội dung y khoa nằm ngoài cam kết.

---

#### **C02 Chia sẻ hồ sơ theo mục đích và thời hạn**

**Màn hình chính.** S02 Chia sẻ và phạm vi quyền. Route `access/{profileId}`. Chủ gói G4.

**Điểm nâng cấp.** Lời mời, đồng ý chia sẻ, phạm vi thao tác, đầu mối liên hệ và thu hồi được thiết kế trong một vòng đời. Quyền thay đổi theo hồ sơ, nhiệm vụ và đợt hỗ trợ; quyền được gọi điện/video tách khỏi quyền đọc dữ liệu sức khỏe.

**Tình huống cụ thể.** Một người trưởng thành cho chị gái xem thuốc và thẻ khẩn cấp, còn người hỗ trợ từ xa chỉ xem lịch trong đợt hai tuần. Cả hai có thể liên hệ theo chính sách đã chọn nhưng không tự xem ghi chú riêng hoặc chia sẻ tiếp.

**Màn hình và thành phần.** Danh sách quan hệ, tạo lời mời mã/deep link, giải thích mục đích, nhóm dữ liệu và hành động, thời hạn, đầu mối tại chỗ, thu hồi và nhật ký truy cập tối thiểu. Người nhận xem rõ điều kiện trước chấp nhận.

**Thao tác và kết quả nhìn thấy.** Tạo hoặc nhận lời mời, chọn dữ liệu/hành động được phép, đặt hạn và thu hồi. Người dùng nhìn thấy từng người được xem gì và quyền đang chờ, có hiệu lực hay đã hết.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Chủ hồ sơ chọn đúng người nhận và mục đích, không mặc định mọi thành viên gia đình được xem.
- **Bước 2.** Người nhận đăng nhập đúng tài khoản, xem và chấp nhận/từ chối lời mời một lần có hạn.
- **Bước 3.** Với người hỗ trợ, chấp nhận lời mời chỉ mở trao đổi đề xuất; chỉ kích hoạt grant khi đợt đã chốt và đủ điều kiện đồng ý/thời gian.
- **Bước 4.** API lấy actor từ token, kiểm tra scope, hành động, thời gian máy chủ và trạng thái quan hệ trước đọc/ghi/cấp token gọi.
- **Bước 5.** Chủ hồ sơ thu hồi một phần hoặc toàn bộ; phát `AccessChanged` cho màn đang mở, đồng bộ, lịch nhắc và phiên gọi.
- **Bước 6.** Giữ lịch sử tối thiểu để chủ hồ sơ biết quyền nào đã được cấp hoặc bị thu hồi.

**Trạng thái và xử lý lỗi.** Lời mời có chờ nhận, nhận, từ chối, hết hạn và thu hồi. Grant có chưa tới hiệu lực, hiệu lực, hết hạn và bị thu hồi. Mã sai tài khoản, replay và link cũ đều bị chặn. Server từ chối yêu cầu mới theo quyền hiện hành; UI có thể cập nhật sau tín hiệu mạng nên không hứa xóa tức thời ở máy offline.

**Dữ liệu và ranh giới API.** `Invitation`, `Consent`, `ProfileGrant`, `CallPolicy`, `CareContact`, `AccessAudit`. Quyền là giao của scope đã cấp, thời hạn và điều kiện đợt; không lấy role phía client làm bằng chứng. Cung cấp `checkAccess` (`AccessChecker`), `listVisibleProfiles`, `canCall` và `AccessChanged` cho cả nhóm.

**Kỹ thuật Android:** Firebase Auth token, Android App Links, Firestore listener, Security Rules và API máy chủ cùng một mô hình quyền. Room tách cache theo tài khoản/hồ sơ; Lifecycle kiểm tra lại khi foreground hoặc mở push.

**Task triển khai.** Chủ gói G4 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C02-T01.** Chốt bảng scope/action và CallPolicy với tất cả chủ miền dữ liệu.
- **C02-T02.** Làm tạo/nhận lời mời và đồng ý có giải thích theo mục đích.
- **C02-T03.** Viết `checkAccess` và Rules/API, kiểm tra actor từ token.
- **C02-T04.** Gắn grant với đợt và giờ máy chủ, hỗ trợ thu hồi một scope.
- **C02-T05.** Làm danh bạ ưu tiên theo hồ sơ, không tự đọc toàn danh bạ máy.
- **C02-T06.** Xây `AccessChanged` và audit không chép nội dung sức khỏe.
- **C02-T07.** Kiểm thử ma trận quyền bằng cả UI và lời gọi API trực tiếp.

**Giới hạn và mở rộng.** Không coi quan hệ gia đình là bằng chứng đại diện hợp pháp. Dùng dữ liệu giả trong demo; trước dữ liệu thật phải chốt chủ thể/đồng ý phù hợp. Không triển khai xác minh chứng chỉ nghề nghiệp trong luồng này.

---

#### **C03 Nhập thuốc đa nguồn và đối chiếu danh mục DAV**

**Màn hình chính.** S03 Nhập và đối chiếu thuốc. Route `medication/import/{profileId}`. Chủ gói G2.

**Điểm nâng cấp.** Nhập tay, quét đơn và quét bill cùng tạo bản nháp có nguồn, đi qua tìm ứng viên và xác nhận. Nhập tay có gợi ý; OCR được đối chiếu bằng tên, hàm lượng, dạng và nhà sản xuất, không chỉ lấy chuỗi tên gần nhất.

**Tình huống cụ thể.** Một bill ghi tên viết tắt và số hộp, còn đơn ghi hướng dẫn dùng. Người dùng chọn loại ảnh, sửa các dòng OCR, chọn đúng biến thể thuốc, rồi quyết định lưu giao dịch mua hoặc đưa thuốc vào danh mục đang dùng.

**Màn hình và thành phần.** Cổng nhập gồm Nhập tay/Đơn thuốc/Bill; camera/chọn ảnh, ảnh gốc cạnh các dòng nhận dạng, gợi ý top ứng viên, nhãn thiếu hoặc mơ hồ, Không tìm thấy và xác nhận từng dòng. Có màn rà danh mục đang dùng/tạm dừng/đã ngừng/chưa rõ.

**Thao tác và kết quả nhìn thấy.** Quét hoặc gõ tên, sửa chữ sai, chọn biến thể và xác nhận. Màn trả bản nháp/đơn hoặc bill đã rà với các dòng chưa rõ còn được đánh dấu, không tự thêm lịch từ bill.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Chọn hồ sơ và loại tài liệu; app không tự coi bill là đơn.
- **Bước 2.** OCR tạo bản chữ; bộ tách dòng tạo nháp gồm trường thực sự đọc được. AI chỉ hỗ trợ tách trường nếu có cấu hình và đồng ý gửi dữ liệu.
- **Bước 3.** Tìm trong snapshot DAV cục bộ: chuẩn hóa để tìm kiếm, truy xuất ứng viên, ưu tiên thêm hàm lượng/dạng/số đăng ký khi có.
- **Bước 4.** Người dùng đối chiếu tên, hàm lượng, dạng và nguồn; không đủ dữ liệu thì giữ chưa xác định hoặc nhập khai báo.
- **Bước 5.** Đơn đã xác nhận có thể dùng để lập lịch; bill đã xác nhận tạo giao dịch mua chờ đối soát đơn vị/lô ở C05.
- **Bước 6.** Đưa mục vào danh sách đang dùng là thao tác rà soát riêng; việc mua không tự xác nhận sử dụng.
- **Bước 7.** Lưu provenance và revision để thẻ khẩn cấp biết dữ liệu mới đã thay đổi.

**Trạng thái và xử lý lỗi.** Mỗi dòng có OCR nháp, cần sửa, nhiều ứng viên, không tìm thấy và đã xác nhận. Không tự điền liều từ catalog, không biến số hộp thành số lần uống. Có thể hủy từng dòng hoặc cả chứng từ. Bill chứa hàng không phải thuốc phải cho bỏ qua; retry không nhập mua hai lần.

**Dữ liệu và ranh giới API.** `CatalogDrug` chỉ là danh mục tra cứu; `Prescription`/`Item`, `PurchaseDraft`/`Line` và `MedicationUse` là dữ liệu cá nhân. Bản dữ liệu đã có 55.030 ID nguồn, 44.826 chuỗi tên; 18.790 hàng thiếu trường hàm lượng riêng. Giữ nguồn/trạng thái thiếu và cờ thu hồi, không coi toàn bộ catalog là sản phẩm hiện được phép lưu hành.

**Kỹ thuật Android:** CameraX, ML Kit Text Recognition, Room/FTS4, tìm kiếm không dấu và debounce bằng Flow, Coroutines IO, form Compose cho xác nhận. Snapshot catalog phải có version/checksum; không gọi DAV mỗi lần gõ. LLM gateway trả JSON cần validate, không ghi trực tiếp.

**Task triển khai.** Chủ gói G2 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C03-T01.** Import catalog theo schema app; giữ ID nguồn và trường gốc, chỉ chuẩn hóa cột tìm kiếm.
- **C03-T02.** Làm gợi ý nhập tay có debounce, danh sách biến thể và Không tìm thấy.
- **C03-T03.** Tích hợp camera/OCR và hiển thị ảnh đối chiếu.
- **C03-T04.** Tách schema cho đơn và bill, đánh dấu trường thiếu; thêm gateway tùy cấu hình.
- **C03-T05.** Làm chọn ứng viên/xác nhận từng dòng và rà trạng thái dùng.
- **C03-T06.** Cung cấp `Prescription`/`MedicationSummary API` và `PurchaseDraft` cho C04/C05.
- **C03-T07.** Chống nhập lặp bằng `requestId`/chứng từ, không tự gộp chỉ vì ảnh hoặc tên giống.
- **C03-T08.** Chuẩn bị tập ảnh được phép dùng, gán nhãn và báo kết quả nhận dạng thực tế.

**Giới hạn và mở rộng.** Chốt demo ảnh in rõ và một số bố cục bill; không hứa đọc mọi chữ viết tay. 55.030 bản ghi không phải tập ảnh để train. Huấn luyện model mới cần ảnh được phép sử dụng/gán nhãn và đánh giá riêng, nằm ngoài cam kết.

---

#### **C04 Điều phối đợt dùng thuốc và xác nhận từng lần**

**Màn hình chính.** S04 Thuốc hôm nay. Route `medication/today/{profileId}`. Chủ gói G2.

**Điểm nâng cấp.** Lịch dự kiến, lần cần thực hiện, phản hồi và nguồn ghi nhận là một vòng đời có đối soát. Nhắc, thao tác trong app và câu nói với AI cùng dùng một thẻ xác nhận; có sửa sai bằng bản điều chỉnh được lưu dấu.

**Tình huống cụ thể.** Bố và con cùng hỗ trợ mẹ, hai người bấm xác nhận cùng một lần. Hệ thống ghi một kết quả hợp lệ, tồn kho không bị trừ hai lần; việc chưa phản hồi hiện Chưa xác nhận thay vì kết luận đã bỏ thuốc.

**Màn hình và thành phần.** Danh mục lịch, trình tạo lịch từ dữ liệu đã xác nhận, xem trước các lần, thẻ hôm nay, hoãn, nguồn khai báo, người ghi, kết quả theo khoảng ngày và các mục cần rà lại.

**Thao tác và kết quả nhìn thấy.** Mở đúng lần thuốc, kiểm tra rồi xác nhận hoặc hoãn. Thẻ đổi sang kết quả đã ghi, giờ nhắc mới hoặc chờ đồng bộ; người dùng xem được lịch sử và người xác nhận.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Từ thuốc/đơn đã xác nhận, người dùng đặt giờ và khoảng hiệu lực; xem trước trước khi chốt.
- **Bước 2.** Sinh occurrence có mã ổn định theo lịch/ngày/múi giờ và gửi Local Scheduler (`T02a`).
- **Bước 3.** Tới giờ, mở thẻ đúng người/thuốc/lần; nghe nội dung nếu muốn.
- **Bước 4.** Đã uống cần xác nhận; Hoãn chỉ thay thời điểm nhắc. Nhiều thuốc cùng giờ phải chọn mục tiêu rõ.
- **Bước 5.** API kiểm tra quyền/version và khóa theo `occurrenceId`, liên kết `InventoryMovement` bằng cùng `actionId`.
- **Bước 6.** Ghi thay phải có scope và lưu người khai báo/người ghi, không suy kết quả từ cuộc gọi.
- **Bước 7.** Khi sửa kết quả hoặc ngừng lịch, tạo điều chỉnh có lý do, giữ lịch sử và đối soát nhắc/tồn liên quan.

**Trạng thái và xử lý lỗi.** Occurrence có sắp tới, tới giờ/chưa xác nhận, được hoãn và đã ghi kết quả; overdue chỉ phản ánh thời gian chưa có phản hồi. Offline của chủ hồ sơ có chờ đồng bộ; người chia sẻ phải xác minh trực tuyến. Quyền hoặc lịch đổi trong lúc mở thẻ có thể làm request cuối bị từ chối. Nếu `IntakeRecord` ghi nhận thực tế hợp lệ nhưng kho thiếu hoặc đơn vị chưa khớp, vẫn giữ bản ghi đã xác nhận và đánh dấu phần xuất kho cần đối soát; không xóa lần dùng để làm khớp tồn. Giao dịch kho do C05 kiểm tra riêng theo cùng `actionId`.

**Dữ liệu và ranh giới API.** `MedicationSchedule`, `ScheduleVersion`, `MedicationOccurrence`, `IntakeRecord`, `ConfirmationSource` và `CorrectionEvent`. Đợt dùng thuốc là kế hoạch do người dùng xác nhận, không do AI quyết định. `Medication Action API` cung cấp `lastRecordedIntake` có nguồn cho thẻ; Scheduler (`T02a`) không sở hữu `IntakeRecord`.

**Kỹ thuật Android:** Room transaction, StateFlow, AlarmManager/notification actions qua `T02a`, WorkManager outbox và server transaction/idempotency. PendingIntent theo mã occurrence/version, đối soát sau reboot/đổi giờ và khi online lại.

**Task triển khai.** Chủ gói G2 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C04-T01.** Thiết kế occurrence ID và quy tắc thay lịch theo múi giờ.
- **C04-T02.** Làm tạo lịch, preview và đổi/ngừng có xem trước ảnh hưởng.
- **C04-T03.** Xây thẻ xác nhận dùng chung cho UI, notification và AI.
- **C04-T04.** Viết API chống trùng và liên kết bút toán tồn.
- **C04-T05.** Làm hoãn, chờ đồng bộ và điều chỉnh có lý do.
- **C04-T06.** Làm tổng hợp theo ngày, giữ nhãn chưa xác nhận và nguồn ghi.
- **C04-T07.** Kiểm thử cạnh tranh hai máy, retry và quyền thay đổi giữa tác vụ.

**Giới hạn và mở rộng.** Không đề nghị bù liều hoặc thay đổi điều trị. Lịch nhắc phụ thuộc quyền và giới hạn Android; demo phải đo trên máy thật. Theo dõi việc dùng thuốc là dữ liệu ghi nhận, không chứng minh đã uống thực tế.

---

#### **C05 Kho thuốc gia đình và quản lý cấp phát theo lô**

**Màn hình chính.** S05 Kho thuốc gia đình. Route `inventory/{householdId}`. Chủ gói G2.

**Điểm nâng cấp.** Một kho dùng chung có vị trí cất, lô, hạn dùng và sổ nhập xuất. Thuốc mua được đối soát trước nhập; lấy cho từng người, hoàn trả và sửa sai đều có chứng từ. Quyền xem kho không tự cấp quyền xem hồ sơ sức khỏe của người nhận.

**Tình huống cụ thể.** Gia đình mua hai hộp thuốc từ bill, chia một hộp ở tủ nhà và một hộp mang đi. Hai người cùng lấy từ một lô; hệ thống kiểm tra lượng còn lại và giữ người nhận trong phần dữ liệu có quyền, không để lịch sử kho tiết lộ bệnh của cả nhà.

**Màn hình và thành phần.** Màn S05 Kho thuốc gia đình gồm vị trí/lô, số tồn theo đơn vị, hạn dùng và cảnh báo. Các màn con là đối soát bill, nhập hoặc cấp phát, chuyển vị trí, kiểm kê và xem chứng từ/bút toán bù.

**Thao tác và kết quả nhìn thấy.** Đối soát bill để nhập, chọn lô lấy ra hoặc chuyển vị trí, nhập số kiểm kê và lý do điều chỉnh. Màn cập nhật tồn, vị trí, hạn và chứng từ; lượng chờ đối soát có nhãn riêng.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Chọn kho gia đình và vị trí cất; kiểm tra quyền quản lý kho tách với quyền hồ sơ.
- **Bước 2.** Nhận `PurchaseDraft` đã xác nhận từ C03 hoặc nhập chứng từ; đối chiếu số hộp/vỉ/viên, lô, hạn và quy cách. Thiếu quy đổi thì giữ nháp, không tự suy số viên.
- **Bước 3.** Chốt nhập bằng `requestId` cố định; ledger ghi nguồn và số lượng theo đơn vị chuẩn đã được người dùng xác nhận.
- **Bước 4.** Chọn lấy ra, cấp cho hồ sơ có quyền hoặc chuyển vị trí; transaction kiểm tra tồn và version. Chuyển vị trí tạo cặp xuất/nhập cùng một transaction, không làm tăng tổng tồn.
- **Bước 5.** Một lần dùng ở C04 chỉ trừ kho khi đã liên kết lô và đơn vị tương thích. Nếu chưa liên kết, hiển thị chưa ghi xuất, không tự trừ một lô bất kỳ.
- **Bước 6.** Kiểm kê thực tế, hoàn trả hoặc sửa sai bằng bút toán có lý do và liên kết nguồn; không sửa âm thầm chứng từ đã chốt.
- **Bước 7.** Xem tồn thấp/hạn dùng, lọc vị trí và lô. Chỉ ước tính số ngày còn đủ khi lịch, lượng mỗi lần và đơn vị đã xác nhận tương thích; còn thiếu thì báo chưa đủ dữ liệu.

**Trạng thái và xử lý lỗi.** Nháp, chờ đối soát, đã ghi sổ, cần điều chỉnh và lỗi đồng bộ có nhãn riêng. Cam kết demo không cho xuất vượt tồn hoặc từ lô đã hết hạn; đây là quy tắc quản lý kho, không phải kết luận chất lượng thuốc. Tồn chờ offline hiển thị tạm tính; xuất kho dùng chung phải online để kiểm tra cạnh tranh. Cấp phát không đồng nghĩa đã uống. Bản ghi đã dùng từ C04 không bị xóa khi tồn chưa đủ; giữ mục xuất cần đối soát, chỉ chốt ledger khi kiểm tra tồn/đơn vị hợp lệ.

**Dữ liệu và ranh giới API.** `HouseholdInventory`, `StockLocation`, `MedicineLot`, `InventoryMovement`, `ReceiptLink`, `StockAlert` và `AllocationLink`. Ledger là nguồn tính tồn; C04 cung cấp `IntakeRecord`/`actionId`, C03 cung cấp chứng từ mua. Danh sách kho chỉ trả thông tin thuốc/lượng được cấp; người nhận và liên kết hồ sơ qua API lọc quyền, không lộ trên push chung.

**Kỹ thuật Android:** Room transaction/aggregate và Flow, Compose form kiểm tra đơn vị, WorkManager đồng bộ/đối soát cảnh báo, AlarmManager qua `T02a` cho nhắc hạn đã cấu hình. API máy chủ transaction kiểm tồn/idempotency; UI Android trình bày số thực, số chờ và lịch sử bù.

**Task triển khai.** Chủ gói G2 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C05-T01.** Thiết kế kho gia đình, vị trí/lô và hai phạm vi quyền kho/hồ sơ.
- **C05-T02.** Làm tiếp nhận bill, bộ quy đổi đơn vị có xác nhận và nhập kho chống lặp.
- **C05-T03.** Làm xuất/cấp phát và chuyển vị trí bằng ledger có kiểm tra tồn.
- **C05-T04.** Kết nối `actionId` của lần thuốc, không trừ lại khi gửi lại hoặc sửa kết quả.
- **C05-T05.** Làm kiểm kê, hoàn trả và bút toán bù có lý do/chứng từ.
- **C05-T06.** Làm tồn thấp, hạn dùng và ước tính còn đủ có điều kiện dữ liệu.
- **C05-T07.** Làm màn tra vị trí/lô/lịch sử, lọc phần thông tin người nhận theo quyền.
- **C05-T08.** Test hai người lấy cùng lô, mất mạng, thiếu quy đổi, hết hạn và sửa sai.

**Giới hạn và mở rộng.** Không gợi ý tự chọn thuốc hoặc thay thế điều trị. Không kết nối nhà thuốc, bán thuốc hay đặt mua tự động. QR/mã vạch hộp thuốc để nhận diện sản phẩm và quản lý dây chuyền bảo quản là mở rộng; thiết bị dùng lại thuộc C22.

---

#### **C06 Hành trình khám và bộ thông tin mang theo**

**Màn hình chính.** S06 Chuẩn bị và ghi kết quả khám. Route `visits/{visitId}`. Chủ gói G3.

**Điểm nâng cấp.** Trước, trong và sau một lần khám được liên kết: lịch, người đi cùng, câu hỏi, checklist, bản tổng hợp và kết quả. Bản gửi đi có phạm vi và ngày tạo, mở được nguồn, không chỉ là một màn lưu lịch hoặc ghi kết quả.

**Tình huống cụ thể.** Trước tái khám, người dùng chọn hai tuần dữ liệu, xem các triệu chứng/số đo/thuốc đã ghi, bỏ mục riêng tư rồi tạo PDF. Sau khám họ lưu giấy khám và đối chiếu đơn mới, không để app tự thay mọi lịch.

**Màn hình và thành phần.** Lịch hẹn, bộ chuẩn bị theo lần khám, câu hỏi, chọn dữ liệu theo ngày, preview/PDF, kết quả và tài liệu sau khám. Các tab là một hành trình, không tính riêng theo người lớn/trẻ em.

**Thao tác và kết quả nhìn thấy.** Chọn lần khám, chuẩn bị thông tin, bỏ phần không muốn gửi và xem PDF trước chia sẻ. Sau khám lưu nguồn mới; màn thể hiện lịch, bản tổng hợp và kết quả liên kết cùng một lần khám.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Tạo hẹn do người dùng nhập, chọn người đi cùng và nhắc.
- **Bước 2.** Chuẩn bị checklist/câu hỏi, chọn dữ liệu có nguồn từ thuốc, sức khỏe và chăm sóc.
- **Bước 3.** Xem preview, bỏ mục không muốn gửi, kiểm tra lại quyền rồi tạo PDF bằng dữ liệu xác định.
- **Bước 4.** Mở trình chia sẻ theo thao tác người dùng; không ghi đã gửi khi hủy.
- **Bước 5.** Sau khám lưu ghi chép/tài liệu/đơn mới, nêu dữ liệu do người dùng nhập.
- **Bước 6.** Nếu đơn hoặc ngày hẹn đổi, hiển thị nguồn và chuyển tới C17 để người dùng rà/chốt thay đổi thuốc. C06 không tự đổi lịch C04.

**Trạng thái và xử lý lỗi.** Hẹn có dự kiến, đổi, hủy và đã ghi kết quả. Bản tổng hợp có nháp, preview và xuất; thiếu dữ liệu vẫn hiển thị rõ phần trống. Tài liệu bị xóa hoặc mất quyền không làm ứng dụng mở nhầm bản khác.

**Dữ liệu và ranh giới API.** `VisitAppointment`, `VisitQuestion`, `VisitRecord`, `PreparationChecklist`, `ReportRequest`/`Snapshot`. Report lấy DTO theo scope từ C01/C04/C07/C09/C21; PDF không chứa `PrivateNote`. Bản ngắn thẻ khẩn cấp được render qua cùng `Report API`.

**Kỹ thuật Android:** Compose DatePicker, Room, Navigation, `PdfDocument` nhiều trang, FileProvider và Sharesheet. Truy vấn/tạo PDF trên Coroutines IO; chỉ giữ tệp tạm theo chính sách đã công bố.

**Task triển khai.** Chủ gói G3 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C06-T01.** Chốt Visit/Report DTO và liên kết lịch sử/tài liệu.
- **C06-T02.** Làm hẹn, người đi cùng, checklist/câu hỏi và cập nhật nhắc.
- **C06-T03.** Làm chọn ngày/nhóm dữ liệu, preview có nhãn nguồn.
- **C06-T04.** Dựng PDF nhiều trang và bản ngắn của thẻ khẩn cấp.
- **C06-T05.** Làm ghi kết quả và chuyển nguồn đơn đã xác nhận sang luồng đối chiếu C17.
- **C06-T06.** Kiểm tra dữ liệu rỗng, quyền đổi lúc xuất và dọn tệp tạm.
- **C06-T07.** Cung cấp Summary/Report API cho các luồng khác.

**Giới hạn và mở rộng.** Không đặt lịch trực tiếp với bệnh viện hoặc tự diễn giải xét nghiệm. Tổng hợp chính dùng truy vấn/khuôn mẫu, không phụ thuộc AI để tránh thêm dữ liệu không có nguồn.

---

#### **C07 Nhật ký sức khỏe và đối chiếu diễn biến**

**Màn hình chính.** S07 Sức khỏe theo thời gian. Route `tracking/{profileId}`. Chủ gói G3.

**Điểm nâng cấp.** Các số đo, triệu chứng, sinh hoạt và bước chân dùng chung hệ thống bản ghi có đơn vị/nguồn. Người dùng đối chiếu chúng trên một trục thời gian, chọn khoảng tổng hợp và liên kết các mốc thuốc hoặc khám mà không suy quan hệ nguyên nhân.

**Tình huống cụ thể.** Người trẻ sau chấn thương ghi sinh hoạt và triệu chứng theo ngày; người nhà lọc cùng mốc hẹn và đợt thuốc để chuẩn bị trao đổi. Người lớn tuổi có thể nhập số đo bằng cùng thành phần, không tạo app con riêng cho từng đối tượng.

**Màn hình và thành phần.** Nhập theo loại bản ghi, giá trị/đơn vị/thời điểm/nguồn, đồ thị theo loại, bộ lọc ngày, mốc sự kiện, ngưỡng cá nhân và bản tổng hợp. Bước chân có phiên bắt đầu/kết thúc và nhập tay.

**Thao tác và kết quả nhìn thấy.** Ghi số đo hoặc mở phiên bước, lọc ngày và chạm điểm biểu đồ để xem nguồn. Màn cho thấy diễn biến, khoảng thiếu dữ liệu và sự kiện vượt ngưỡng đã cấu hình, không đưa chẩn đoán.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Chọn loại dữ liệu và hồ sơ, nhập hoặc mở phiên cảm biến khi được cấp quyền.
- **Bước 2.** Kiểm tra đơn vị và thời gian; lưu nguồn manual/sensor cùng người ghi.
- **Bước 3.** Xem đồ thị theo loại, bật mốc sự kiện liên quan đúng quyền; không cộng đơn vị khác nhau.
- **Bước 4.** Người dùng nhập ngưỡng được hướng dẫn hoặc tự chọn và thấy rõ người đặt/hiệu lực.
- **Bước 5.** Vượt ngưỡng tạo một sự kiện sau đồng bộ tới người được phép, không tự phân loại cấp cứu.
- **Bước 6.** Chọn khoảng ngày để tổng hợp dữ liệu đã ghi cho C06/C09.

**Trạng thái và xử lý lỗi.** Dữ liệu thiếu, ngoài phạm vi nhập và đơn vị sai cần tách. Phiên bước xử lý counter giảm/reboot, không lấy tổng counter máy làm bước riêng. Khi mất quyền, bỏ cả mốc sự kiện và chi tiết. Khoảng trống không được tự nội suy thành kết quả thực tế.

**Dữ liệu và ranh giới API.** `VitalMeasurement`, `SymptomEvent`, `Nutrition`/`Water`/`SleepEntry`, `ActivityEntry`, `StepSession`, `UserThreshold` và `SummaryQuery`. Summary giữ `sourceIds`/revision. Ghi chú riêng ở C16 không được trả qua API tổng hợp.

**Kỹ thuật Android:** Room aggregate, Flow, Compose Canvas, SensorManager `TYPE_STEP_COUNTER` và `ACTIVITY_RECOGNITION`, Lifecycle/Coroutines. WorkManager đồng bộ; Scheduler cục bộ (`T02a`)/FCM (`T02b`) phát sự kiện theo quyền.

**Task triển khai.** Chủ gói G3 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C07-T01.** Thiết kế schema bản ghi và validator theo loại/đơn vị.
- **C07-T02.** Làm form chung có trường đặc thù, nguồn và người ghi.
- **C07-T03.** Vẽ đồ thị và mốc sự kiện, chỉ so sánh loại dữ liệu hợp lệ.
- **C07-T04.** Tích hợp phiên bước và nhập tay, tránh cộng trùng.
- **C07-T05.** Làm ngưỡng có nguồn và event chống lặp.
- **C07-T06.** Viết Summary API theo ngày và nguồn dữ liệu.
- **C07-T07.** Kiểm thử máy không có cảm biến, bản ghi qua nửa đêm và sửa đồng thời.

**Giới hạn và mở rộng.** Cam kết cảm biến bước trong phiên có hiển thị; Health Connect và đo nền liên tục là mở rộng. Không dùng camera đo SpO2 hoặc thiết bị chưa được tích hợp; SpO2 là số người dùng nhập từ nguồn của họ.

---

#### **C08 Mốc chăm sóc mẹ bé và tăng trưởng có tham chiếu**

**Màn hình chính.** S08 Hành trình mẹ bé. Route `maternal-child/{profileId}`. Chủ gói G3.

**Điểm nâng cấp.** Các nghiệp vụ có quy tắc riêng được giữ trong một luồng giai đoạn: thai kỳ theo mốc người dùng nhập, liên kết hồ sơ sau sinh, nhật ký bé và đường WHO. Lịch hẹn, tài liệu, quyền và bàn giao dùng lại hệ thống chung.

**Tình huống cụ thể.** Gia đình theo dõi thai kỳ, lưu checklist và lịch khám. Sau sinh tạo hồ sơ bé có liên kết phù hợp, ghi chăm bé và số đo; bản tổng hợp ngày phục vụ người tiếp ca. Không phải bản sao tính năng người lớn chỉ thay tên đối tượng.

**Màn hình và thành phần.** Trang giai đoạn, mốc dự sinh, checklist, liên kết lịch khám, nhật ký bé theo loại sự kiện, số đo/đồ thị WHO và lối mở sổ tiêm chủng C21.

**Thao tác và kết quả nhìn thấy.** Cập nhật mốc, liên kết hồ sơ sau sinh, ghi chăm bé và nhập số đo. Màn hiển thị giai đoạn, tổng hợp trong ngày và đường tham chiếu phù hợp; dữ liệu ngoài miền được ghi rõ.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Nhập ngày dự sinh có nguồn, hiển thị mốc ước tính và lịch/checklist đã chốt.
- **Bước 2.** Khi ngày thay đổi, xem trước ảnh hưởng, không tự dời các lịch hẹn đã xác nhận.
- **Bước 3.** Sau sinh, tạo/liên kết hồ sơ bé và chọn phạm vi chia sẻ riêng, không sao chép toàn bộ quyền của mẹ.
- **Bước 4.** Ghi ăn/ngủ/thay tã và tổng hợp theo ngày, xử lý ngủ qua nửa đêm.
- **Bước 5.** Nhập cân nặng/chiều dài hoặc chiều cao, kiểm tra tuổi/loại đo và vẽ đúng bảng WHO đã đóng gói.
- **Bước 6.** Chọn dữ liệu đưa vào bàn giao; mở C21 (thuộc G2) để đối soát mũi tiêm khi cần, không giữ một sổ tiêm riêng trong C08.

**Trạng thái và xử lý lỗi.** Mốc thai kỳ là ước tính từ dữ liệu nhập. Bảng WHO ban đầu giới hạn 0–5 tuổi và hai chỉ số theo tuổi/giới tính tương ứng. Thiếu dữ liệu hoặc ngoài miền thì giữ bản ghi nhưng không vẽ tham chiếu giả. Nhập trùng gần nhau chỉ cảnh báo để người dùng xem.

**Dữ liệu và ranh giới API.** `Pregnancy`, `MaternalEvent`, `ProfileLink`, `BabyCareEvent`, `ChildMeasurement`, `WHOTableVersion`. Các loại sự kiện có handler riêng, cùng API Summary/Visit/Document của hệ thống. `VaccinationEvent` thuộc C21 (G2 sở hữu); C08 chỉ đọc DTO theo quyền.

**Kỹ thuật Android:** Room quan hệ và truy vấn khoảng thời gian, `java.time`, Compose form/Canvas, WHO data đóng gói có nguồn/phiên bản; Scheduler (`T02a`) dùng lại. Không phụ thuộc AI để tính mốc hoặc đường tham chiếu.

**Task triển khai.** Chủ gói G3 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C08-T01.** Thiết kế giai đoạn và `ProfileLink`, scope riêng của mẹ/bé.
- **C08-T02.** Làm mốc dự sinh/checklist và xem trước khi sửa.
- **C08-T03.** Làm nhật ký bé và tổng hợp thời lượng/đơn vị.
- **C08-T04.** Chuẩn hóa hai bộ WHO, trục và chú giải.
- **C08-T05.** Làm tổng hợp giai đoạn và adapter đọc sổ tiêm C21 (từ G2), không tạo bản sao dữ liệu.
- **C08-T06.** Cung cấp dữ liệu cho hành trình khám và bàn giao.
- **C08-T07.** Kiểm thử biên tuổi, kiểu đo, mốc thiếu và thay quyền.

**Giới hạn và mở rộng.** Không tự khuyến nghị lịch tiêm hoặc chăm sóc y khoa theo tuần. Ảnh cột mốc và thêm nhiều chỉ số chuẩn là mở rộng sau khi hai chỉ số chính được kiểm tra.

---

#### **C09 Kế hoạch chăm sóc cộng tác và bàn giao theo nguồn**

**Màn hình chính.** S09 Việc chăm sóc và bàn giao. Route `care/{profileId}`. Chủ gói G4.

**Điểm nâng cấp.** Một cơ chế giao việc dùng cho người nhà lẫn người hỗ trợ từ xa, có người phụ trách, kết quả, lần liên hệ và xác nhận nhận bàn giao. Kết quả tự khai báo và chứng cứ hệ thống được ghi khác nhau.

**Tình huống cụ thể.** Người chăm sóc ở nhà hoàn thành việc chuẩn bị giấy tờ, người ở xa gọi hỏi thăm. Cả hai gửi bàn giao trong cùng hồ sơ. Người tiếp ca nhìn rõ việc nào xong, việc nào cần hỏi lại và thông tin thuốc chỉ được tham chiếu từ bản ghi hợp lệ.

**Màn hình và thành phần.** Bảng việc theo hồ sơ/ngày/người, giao việc, nhận/đổi người phụ trách, kết quả liên hệ, bản nháp bàn giao, preview, receipt và nội dung bổ sung sau gửi.

**Thao tác và kết quả nhìn thấy.** Nhận và cập nhật việc, chọn dữ liệu gửi bàn giao, người tiếp ca chủ động xác nhận đã nhận. Hai bên nhìn thấy việc còn chờ, bản bàn giao đã gửi và nội dung bổ sung theo thời gian.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Tạo việc từ mẫu hoặc nhập riêng, gắn người/giờ và điều kiện đợt nếu có.
- **Bước 2.** Người nhận xem và nhận việc; đổi người hoặc giờ cập nhật nhắc.
- **Bước 3.** Liên hệ qua C11 hoặc trình gọi; kết quả cuộc gọi chỉ là metadata, người dùng ghi nội dung đã xác nhận.
- **Bước 4.** Chọn việc và bản nguồn được phép để tạo bàn giao, xem trước trước khi gửi.
- **Bước 5.** Người tiếp nhận đọc và chủ động bấm đã nhận; push gửi không thay thao tác này.
- **Bước 6.** Nội dung sau gửi giữ bản chốt; sửa bằng ghi bổ sung có người/thời điểm.
- **Bước 7.** Việc chưa phản hồi tới mốc đã đặt chuyển sự kiện tới đầu mối, không suy là cấp cứu.

**Trạng thái và xử lý lỗi.** Task có chờ nhận, đã nhận, đang làm, hoàn thành và hủy; quá giờ chưa phản hồi phải hiện đúng. Handoff có nháp, đã gửi và đã nhận. Gửi lại không tạo bản mới. Hết quyền trong lúc soạn chặn gửi; không tự gia hạn để hoàn thành nháp.

**Dữ liệu và ranh giới API.** `CareTask`, `TaskOccurrence`, `ContactAttempt`, `CareObservation`, `Handoff`/`Item`, `Receipt` và `FollowUpEvent`. Ca/đợt do C10 cung cấp; cùng luồng vẫn dùng được khi không thuê hay mời người ngoài. Chỉ tham chiếu `IntakeRecord`, không sở hữu kết quả thuốc.

**Kỹ thuật Android:** Compose bảng trạng thái, Room quan hệ/Flow, Navigation, WorkManager outbox; máy chủ tạo sự kiện quá hạn có idempotency. FCM (`T02b`) chỉ gửi mã sự kiện và người nhận được kiểm tra quyền khi mở.

**Task triển khai.** Chủ gói G4 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C09-T01.** Thiết kế Task/Handoff state machine chung cho mọi người tham gia.
- **C09-T02.** Làm giao/nhận/đổi nhiệm vụ, template và nhắc.
- **C09-T03.** Làm nhật ký liên hệ có nguồn/người khai báo.
- **C09-T04.** Tích hợp `CallOutcome` và `Medication Action API` nhưng không tự ghi thuốc.
- **C09-T05.** Làm preview gửi bàn giao, receipt và bổ sung bất biến.
- **C09-T06.** Viết mốc chưa phản hồi và chuyển đúng đầu mối.
- **C09-T07.** Kiểm thử gửi lặp, mất quyền và nhiều người cập nhật.

**Giới hạn và mở rộng.** Không giám sát liên tục hoặc cam kết phản hồi cấp cứu. Ghi chú chăm sóc không phải ý kiến chuyên môn đã được xác minh. Kết thúc đợt không tự đánh dấu mọi việc đã hoàn thành.

---

#### **C10 Tổ chức đợt hỗ trợ từ xa và phân ca**

**Màn hình chính.** S10 Đợt hỗ trợ và lịch ca. Route `support/{engagementId}`. Chủ gói G4.

**Điểm nâng cấp.** Mời người ngoài gia đình theo đích danh, thương lượng công việc/khung giờ bằng đề xuất có phiên bản, kiểm tra trùng ca xuyên gia đình và kết thúc quyền theo đợt. Công việc/bàn giao dùng C09, không tạo bản sao theo vai trò.

**Tình huống cụ thể.** Hai gia đình cùng muốn một người hỗ trợ vào chiều thứ hai. Người nhận chỉ chốt được ca không chồng giờ. Nếu đợt bị hủy, ca tương lai, quyền và khả năng gọi liên quan được đối soát.

**Màn hình và thành phần.** Danh sách đợt, đề xuất và phần thay đổi, xác nhận hai bên, lịch ca/cá nhân, trạng thái nhận ca, xem ảnh hưởng khi đổi/hủy và tổng kết.

**Thao tác và kết quả nhìn thấy.** Hai bên trao đổi và chốt cùng bản đề xuất, chọn ca hoặc thay đổi theo quy trình. Màn cho thấy điều đã thống nhất, ca đã nhận, ca chồng giờ bị từ chối và thời hạn hỗ trợ.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Từ lời mời đã nhận, tạo đề xuất hồ sơ/ngày/nhiệm vụ/đầu mối/phạm vi dữ liệu.
- **Bước 2.** Hai bên chấp nhận hoặc đề xuất lại; xác nhận luôn gắn cùng revision.
- **Bước 3.** Khi đủ đồng ý và tới giờ, kích hoạt grant theo đợt; trước đó không đọc dữ liệu sức khỏe.
- **Bước 4.** Tạo số ca hữu hạn trong khoảng đợt và nhận ca qua giao dịch máy chủ.
- **Bước 5.** Kiểm tra interval overlap trên lịch theo người/ngày, ca qua nửa đêm kiểm tra cả hai ngày.
- **Bước 6.** Đổi sau chốt tạo đề xuất mới, chưa thay bản đang hiệu lực cho tới khi được xác nhận.
- **Bước 7.** Kết thúc/hủy chặn quyền mới, hủy ca tương lai/nhắc và báo C11 ngắt phiên đang liên quan.

**Trạng thái và xử lý lỗi.** Đợt có nháp, chờ xác nhận, đã thống nhất, hiệu lực, kết thúc, từ chối hoặc hủy. Ca có chờ nhận, nhận, đang thực hiện, chờ bàn giao và đã bàn giao/hủy. Chỉ quá giờ không chứng minh đã làm. Các thao tác nhận/đổi/hủy/cấp quyền bắt buộc online.

**Dữ liệu và ranh giới API.** `SupportEngagement`, `Proposal`/`Acceptance`, `SupportShift`, `ShiftReservation` và `Closure`. Transaction dùng tài liệu lịch khóa theo người/ngày cùng `requestId`, không dựa vào việc hai client tự kiểm tra trước.

**Kỹ thuật Android:** Compose lịch/biểu mẫu, `java.time`, Room state, Firestore listener và server transaction. WorkManager đối soát lịch/nhắc sau online; grant và call policy vẫn được kiểm tra tại máy chủ.

**Task triển khai.** Chủ gói G4 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C10-T01.** Chốt state machine, proposal revision và thời gian máy chủ.
- **C10-T02.** Làm đề xuất, so sánh thay đổi, chấp nhận/từ chối.
- **C10-T03.** Viết transaction khóa lịch theo người/ngày.
- **C10-T04.** Làm lịch ca, nhận/đổi và mã ca ổn định.
- **C10-T05.** Gắn C02/C09/Scheduler (`T02a`/`T02b`) và điều kiện hiệu lực.
- **C10-T06.** Viết closure phối hợp thu hồi, hủy nhắc và RTC disconnect.
- **C10-T07.** Test hai máy nhận đồng thời, ca qua ngày, proposal cũ và retry.

**Giới hạn và mở rộng.** Chưa mở sàn tìm người công khai, thu phí/hoàn tiền hoặc xác minh nghề y. Trao đổi trong app là công việc và lịch; tên vai trò không chứng nhận người đó là y tá hay điều dưỡng.

---

#### **C11 Gọi video âm thanh hai chiều gắn ngữ cảnh chăm sóc**

**Màn hình chính.** S11 Cuộc gọi hai chiều. Route `calls/{callId}`. Chủ gói G1.

**Điểm nâng cấp.** Media, cuộc gọi đến, nhận/từ chối/hủy/bận/nhỡ, chuyển audio-only, reconnect và lịch sử là một chức năng liên lạc hoàn chỉnh. Người được chăm sóc và người chăm sóc đều có thể khởi tạo theo quyền. Thành viên gia đình đã kết nối cũng được gọi hai chiều khi có quyền; mở từ kênh C25 (qua interface `CallLauncher`), danh bạ hoặc yêu cầu hỗ trợ C18. Không cần có hồ sơ bệnh hoặc ca chăm sóc để gọi người nhà.

**Tình huống cụ thể.** Người trẻ đang hồi phục gọi video cho chị gái; bà dùng nút lớn gọi người hỗ trợ đang có đợt hiệu lực. Sau cuộc gọi, người chăm sóc có thể mở nhiệm vụ để ghi kết quả nhưng cuộc gọi không tự chứng minh đã thực hiện chăm sóc.

**Màn hình và thành phần.** Chọn người, preview, màn gọi đi/đến/đang gọi, mic/camera/loa/đổi camera, trạng thái mạng, kết thúc và lịch sử gọi/gọi lại. Các nút là task trong luồng, không tách thành tính năng để tăng số lượng.

**Thao tác và kết quả nhìn thấy.** Gọi hoặc nhận, trò chuyện qua video/âm thanh, đổi chế độ rồi kết thúc. Màn hiển thị media thật, thời gian và kết quả cuộc gọi; mất mạng hiện đang nối lại hoặc đã kết thúc.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Call Policy kiểm tra đúng hai tài khoản và quan hệ hiện tại; tạo `CallSession` với `roomId` không chứa thông tin sức khỏe.
- **Bước 2.** Signaling/FCM (`T02b`) báo mời; người nhận bấm nhận, API chuyển trạng thái bằng revision và kiểm tra lại quyền.
- **Bước 3.** Máy chủ cấp token phòng đúng participant; SDK RTC kết nối media sau khi người dùng cấp quyền.
- **Bước 4.** `InCall` chỉ khi quan sát được hai bên đã nối; thiếu camera có thể audio-only khi micro hợp lệ.
- **Bước 5.** Khi mất mạng hiện reconnect, hết thời gian theo cấu hình thì kết thúc rõ; không báo thành công giả.
- **Bước 6.** Hủy/từ chối/nhận muộn/bận được chốt trên máy chủ.
- **Bước 7.** Hết đợt hoặc thu hồi gọi: backend ngắt participant/room theo SDK server và từ chối cấp/refresh token.
- **Bước 8.** Kết thúc giải phóng media, ghi outcome; gọi lại tạo phiên mới và kiểm tra quyền hiện tại.

**Trạng thái và xử lý lỗi.** `Created`, `Ringing`, `Connecting`, `InCall`, `Reconnecting`, `Ended` với reason. Hai người gọi đồng thời phải chỉ giữ phiên hợp lệ theo chính sách. Push đã gửi không phải đã đổ chuông; room connected của một phía chưa phải cuộc gọi hoàn thành. Hết TTL không đủ để tự ngắt kết nối đang chạy.

**Dữ liệu và ranh giới API.** `CallSession`, `ParticipantState`, `CallOutcome`/`Log` và `CallContext`. Media đi qua RTC, Firestore chỉ signaling, FCM (`T02b`) chỉ báo sự kiện. Secret/token cấp máy chủ. `CallContext` giữ mã ngữ cảnh trao đổi, không mở thêm quyền hoặc truyền toàn bộ bệnh sử. `CallContext` hỗ trợ `channelId` hoặc ngữ cảnh chăm sóc tùy chọn; cuộc gọi gia đình có thể không gắn `profileId`. Kênh chat không tự cấp quyền gọi. G1 cung cấp interface `CallLauncher` (gồm các hàm gọn `createCall`/`acceptCall`/`endCall`) để C25 (G3) gọi tích hợp mà không phụ thuộc nội bộ media.

**Kỹ thuật Android:** Phương án thử đầu LiveKit Android SDK cho WebRTC, Core-Telecom và CallStyle theo API đích, runtime `CAMERA`/`RECORD_AUDIO`, Foreground Service đúng loại/quyền và lifecycle. Track camera do RTC SDK quản lý, không giữ CameraX OCR cùng lúc. Backend token và RTC disconnect là phần bắt buộc của luồng.

**Task triển khai.** Chủ gói G1 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C11-T01.** Thử SDK trên hai máy thật, hai chiều và hai điều kiện mạng trước UI đầy đủ.
- **C11-T02.** Chốt state machine và Call Policy với C02.
- **C11-T03.** Viết create/accept/reject/cancel/timeout/token API có idempotency.
- **C11-T04.** Tích hợp SDK video/audio và các điều khiển media.
- **C11-T05.** Làm incoming notification/ongoing service theo thiết bị/API đích.
- **C11-T06.** Xử lý audio focus, xoay máy, reconnect và release tài nguyên.
- **C11-T07.** Viết revoke hook gọi RTC server, không chỉ đóng UI.
- **C11-T08.** Làm outcome/history/call lại và tham chiếu sang task.
- **C11-T09.** Test cạnh tranh trạng thái, sai phòng và không tự ghi chăm sóc.

**Giới hạn và mở rộng.** Chốt 1–1 trong app và incoming nền trên thiết bị/API đã kiểm tra; không hứa force-stop/khóa máy ở mọi hãng. Không auto-answer, ghi âm/video, chia sẻ màn hình hoặc AI nghe. Gọi hệ thống là liên hệ dự phòng, không tính như hoàn thành video.

---

#### **C12 Thẻ thông tin khẩn cấp và bản chia sẻ tối thiểu**

**Màn hình chính.** S12 Thẻ thông tin khẩn cấp. Route `emergency/{profileId}`. Chủ gói G5.

**Điểm nâng cấp.** Tạo bản thông tin ngắn có thuốc hiện hành, lần dùng đã ghi, dị ứng, đầu mối và độ mới của nguồn. Khi nguồn đổi, thẻ nhắc rà lại; người dùng chọn trường để trình bày/chia sẻ thay vì gửi nguyên hồ sơ.

**Tình huống cụ thể.** Người trẻ bị tai nạn không tự trình bày được. Người thân đã có quyền mở đúng hồ sơ trên máy mình để cung cấp thông tin có nguồn; nếu không có quyền/kết nối, app không tự vượt khóa hay khẳng định dữ liệu sẵn có.

**Màn hình và thành phần.** Thẻ ngắn dễ đọc, nguồn và `reviewedAt`, nhãn chưa khai báo/dữ liệu cũ, xem ảnh đơn, chế độ trình bày, chọn trường và xuất bản ngắn qua Report API.

**Thao tác và kết quả nhìn thấy.** Rà dữ liệu, chọn phần sẽ trình bày, mở nguồn và chủ động xuất bản ngắn. Người xem thấy một thẻ dễ đọc, nhãn chưa khai báo/cần rà lại và thời điểm thông tin, không chỉ nút gọi.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Lúc bình thường, chủ hồ sơ rà thuốc, dị ứng và đầu mối; chọn những trường muốn chuẩn bị.
- **Bước 2.** Tạo snapshot gắn revision và nguồn, không dùng AI viết lại danh sách thuốc.
- **Bước 3.** Mở từ home hoặc danh bạ đúng hồ sơ; người xem chia sẻ kiểm tra online.
- **Bước 4.** Nếu nguồn thuốc/tiền sử đã sửa sau `reviewedAt`, hiện Cần rà lại, không âm thầm gọi snapshot là mới nhất.
- **Bước 5.** Người dùng trình bày hoặc chủ động chia sẻ PDF ngắn với ngày tạo; không tự gửi.
- **Bước 6.** Giữ bản trên máy chủ hồ sơ cho ngoại tuyến trong phiên hợp lệ, cùng dấu thời gian.

**Trạng thái và xử lý lỗi.** Chưa khai báo dị ứng khác với tự khai chưa biết có dị ứng. Không có `IntakeRecord` thì ghi Chưa có bản ghi, không suy từ lịch. Thuốc đã ngừng/chưa rõ không hiện như đang dùng chắc chắn. Máy khóa/mất kết nối/người nhà chưa được chia sẻ là giới hạn cần thể hiện trước.

**Dữ liệu và ranh giới API.** `EmergencyCardSnapshot`, `FieldSelection`, `sourceIds`/revisions, `reviewedBy`/`At`. Lấy `MedicationSummary`/`History`/`Contact` theo quyền, render bản ngắn qua C06. Không sao chép `PrivateNote` hoặc toàn bộ tài liệu.

**Kỹ thuật Android:** Room snapshot, Flow so sánh revision, Compose chế độ trình bày, Permission API và `PdfDocument`/FileProvider qua Report API. Không cần backend web công khai hoặc tự sửa Medical ID hệ thống để hoàn thành luồng chính.

**Task triển khai.** Chủ gói G5 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C12-T01.** Chốt `EmergencySummary` DTO và các nhãn dữ liệu thiếu/cũ.
- **C12-T02.** Làm rà soát và chọn trường có nguồn.
- **C12-T03.** Làm snapshot, dirty/stale marker và chế độ trình bày.
- **C12-T04.** Kết nối home/quyền/ảnh nguồn và Report API.
- **C12-T05.** Kiểm tra nguồn đổi, offline của chủ và trường hợp máy khóa.
- **C12-T06.** Chuẩn bị kịch bản người trẻ không tự trình bày bằng dữ liệu giả.

**Giới hạn và mở rộng.** Không cam kết cấp cứu kịp thời hoặc dữ liệu đầy đủ. Có thể hướng dẫn người dùng tự chuẩn bị thông tin khẩn cấp Android và bản in; public QR/link hết hạn cần đồng ý và đánh giá riêng, để mở rộng.

---

#### **C13 Điều hành gia đình theo ngữ cảnh và widget dễ dùng**

**Màn hình chính.** S13 Hôm nay và cấu hình widget. Route `home`. Chủ gói G5.

**Điểm nâng cấp.** Một hàng đợi việc xuyên hồ sơ có quy tắc ưu tiên giải thích được, đưa người dùng tới đúng lần thực hiện và giữ nguyên trạng thái nghiệp vụ. Cùng nguồn có chế độ dễ dùng, hướng dẫn từng bước và widget màn hình chính; các biến thể không được tính thành luồng mới.

**Tình huống cụ thể.** Một phụ huynh xem lịch của con, người trẻ mở thẻ của mình, bà mở nhắc bằng nút lớn. Tất cả dùng chung hành động; home chỉ chọn cách ưu tiên và trình bày phù hợp với quyền và lựa chọn.

**Màn hình và thành phần.** Màn S13 Hôm nay có việc gì gồm bộ chọn hồ sơ, bộ lọc việc chờ, lý do ưu tiên, trạng thái nguồn và thẻ hành động. Màn con cấu hình chữ lớn/lối tắt/widget; widget hai bố cục nhỏ/rộng cho giờ thuốc hoặc việc kế tiếp và nút mở liên hệ.

**Thao tác và kết quả nhìn thấy.** Lọc việc, mở đúng tác vụ, đổi chế độ dễ dùng và cấu hình widget. Màn home đổi theo hồ sơ; widget hiện giờ thuốc/việc kế tiếp, thời điểm cập nhật và nút mở liên hệ theo lựa chọn.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Đăng nhập và chọn hồ sơ đang dùng, tải các thẻ được phép.
- **Bước 2.** Gom các thẻ theo mã nguồn/lần thực hiện, lọc và xếp theo giờ/trạng thái bằng quy tắc; hiển thị lý do ưu tiên. Không dùng AI phân loại mức cấp cứu.
- **Bước 3.** Bấm thẻ mở đúng tác vụ và kiểm tra lại quyền/mục tiêu.
- **Bước 4.** Đổi giữa giao diện thường/dễ dùng, cỡ chữ và lối tắt đã chọn.
- **Bước 5.** Thực hành bằng dữ liệu mẫu; không yêu cầu phải dùng giọng nói.
- **Bước 6.** Quay về home giữ bối cảnh hợp lệ, nhưng đổi hồ sơ/đăng xuất đặt lại nội dung nhạy cảm.
- **Bước 7.** Cấu hình từng widget theo hồ sơ thuộc tài khoản của chính người dùng, chọn bố cục và mức chi tiết; dữ liệu người khác được chia sẻ chỉ mở trong app sau kiểm quyền online.
- **Bước 8.** Chạm widget mở đúng tác vụ trong app, xác thực lại và tải bản hiện hành trước xác nhận. Sau thay đổi dữ liệu/đăng xuất/thu hồi, yêu cầu cập nhật widget và hiển thị `lastUpdated` khi cũ.

**Trạng thái và xử lý lỗi.** Loading, không có việc, nguồn lỗi/chưa cập nhật, hết quyền và xung đột phải phân biệt. Thẻ gom cùng `sourceId`/`occurrenceId` không tạo hai việc từ một sự kiện. Widget có `appWidgetId`/`accountId`/`profileId` riêng và `lastUpdated`; mặc định chỉ hiện nội dung tối thiểu, không hiện tên thuốc/bệnh. Đổi tài khoản hoặc hết quyền làm widget trống/khóa và phải cấu hình lại khi phù hợp.

**Dữ liệu và ranh giới API.** `HomeCard` là bản chiếu chỉ giữ nguồn/mục tiêu, không có bản sao nghiệp vụ; `AccessibilityPreference` và `OnboardingState`. Các miền cung cấp `ActionCard` DTO và route, home không trực tiếp ghi kết quả thuốc hoặc ca. `WidgetConfiguration` lưu tài khoản/hồ sơ/mức chi tiết theo `appWidgetId`; `WidgetSnapshot` là bản chiếu tối thiểu, không là nguồn xác nhận thuốc. Không hiển thị dữ liệu hồ sơ được chia sẻ qua widget trong phạm vi demo.

**Kỹ thuật Android:** Compose Material 3, semantics/TalkBack, Navigation, StateFlow và DataStore; vùng bấm tối thiểu 48dp. Widget dùng Jetpack Glance/AppWidget, cấu hình theo `appWidgetId`, `actionStartActivity` mở route có kiểm quyền và WorkManager yêu cầu cập nhật. Glance dùng thành phần riêng, không sao chép trực tiếp composable Material 3 [33,34].

**Task triển khai.** Chủ gói G5 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C13-T01.** Chốt `ActionCard`/route contract cùng các miền.
- **C13-T02.** Làm home theo hồ sơ và các quy tắc ưu tiên đã giải thích.
- **C13-T03.** Làm chế độ dễ dùng, chữ lớn và lối tắt.
- **C13-T04.** Thêm semantics, thứ tự focus và hỗ trợ bàn phím.
- **C13-T05.** Làm hướng dẫn mẫu, trạng thái lỗi/mất quyền.
- **C13-T06.** Thử tác vụ với người trẻ/phụ huynh/người lớn tuổi có đồng ý, sửa theo điểm cần trợ giúp.
- **C13-T07.** Làm khử thẻ trùng, filter và lý do ưu tiên theo nguồn/trạng thái.
- **C13-T08.** Làm cấu hình Glance widget theo instance, hai bố cục và chế độ ẩn chi tiết.
- **C13-T09.** Làm cập nhật widget, deep link kiểm quyền và dọn dữ liệu khi logout/xóa instance.

**Giới hạn và mở rộng.** Widget nằm trong cam kết ở phạm vi xem và mở nhanh. Không xác nhận đã uống trực tiếp từ màn hình chính, không gọi/video/micro tự động. Cập nhật widget theo sự kiện và khi hệ thống cho phép, có thời điểm cập nhật; AlarmManager/notification (`T02a`) vẫn là cơ chế nhắc giờ. Không cam kết widget đổi đúng từng phút hoặc xuất hiện trên mọi màn khóa.

---

#### **C14 Trợ lý tiếng Việt và hành động được xác nhận**

**Màn hình chính.** S14 Trợ lý tiếng Việt. Route `assistant/{profileId}`. Chủ gói G5.

**Điểm nâng cấp.** Giọng nói, hội thoại và action registry cùng dẫn tới chức năng thật của app. Trợ lý giúp xem lịch, mở bài, hướng dẫn dùng và đề nghị xác nhận đúng lần thuốc; tách lời nói khỏi quyền thực thi.

**Tình huống cụ thể.** Người dùng nói "Tôi uống rồi" khi có hai thuốc cùng giờ. App hiển thị các mục có thể chọn, đọc lại mục tiêu và chỉ ghi sau xác nhận qua Medication API. Nếu AI lỗi, cùng thẻ vẫn dùng bằng nút.

**Màn hình và thành phần.** Nói/Dừng, bản chữ nhận được có sửa, chat chữ lớn, Nghe/Dừng đọc, câu gợi ý, thẻ đề nghị hành động, hủy request và xóa lịch sử.

**Thao tác và kết quả nhìn thấy.** Hỏi bằng chữ hoặc giọng nói, sửa phần nghe sai và rà thẻ đề nghị trước xác nhận. Màn hiển thị câu trả lời, tác vụ được mở hoặc kết quả thật từ app; AI lỗi vẫn có nút thao tác.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Người dùng chủ động bấm Nói hoặc nhập chữ; kiểm tra bản nhận dạng trước gửi.
- **Bước 2.** Gateway lấy ngữ cảnh tối thiểu đúng hồ sơ/quyền và lựa chọn dùng dữ liệu.
- **Bước 3.** Mô hình trả text hoặc action trong allowlist; bộ validator kiểm tra schema/target/expiry.
- **Bước 4.** App mở thẻ cần xác nhận, không ghi thẳng từ text/model.
- **Bước 5.** API nghiệp vụ kiểm tra lại quyền/version/requestId rồi trả kết quả thật cho UI.
- **Bước 6.** Nghe bằng TTS nếu có engine/giọng hỗ trợ; hủy, đổi hồ sơ và gọi điện phải dừng phiên phù hợp.

**Trạng thái và xử lý lỗi.** Thiếu micro/giọng/mạng dùng chữ và nút. Recognition không mặc định offline; kiểm tra khả năng thiết bị. Nhiều mục phù hợp, target cũ, action lạ hoặc ngoài quyền đều không được thực thi. Câu hỏi đổi liều/chẩn đoán được chuyển sang hướng liên hệ chuyên môn thay vì trả quyết định.

**Dữ liệu và ranh giới API.** `VoiceSession` ngắn hạn, `Conversation` do người dùng chọn lưu, `ActionProposal` với `profileId`/`targetId`/`requestId`/`expiry`. Bốn nhóm tác vụ đầu là xem lịch, mở chức năng, mở bài và đề nghị xác nhận lần thuốc. Không dùng catalog làm dữ liệu để tự kê đơn.

**Kỹ thuật Android:** `SpeechRecognizer`, `TextToSpeech`, audio focus, Coroutines và StateFlow; API gateway giữ secret, giới hạn lượt/độ dài/timeout. Function calling hoặc JSON có cấu trúc phải được app/API kiểm tra, không trao quyền truy cập DB cho model.

**Task triển khai.** Chủ gói G5 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C14-T01.** Chốt bốn action, schema và lời giải thích dễ hiểu.
- **C14-T02.** Làm Voice API và state machine start/stop/error, TTS/audio focus.
- **C14-T03.** Viết gateway có Auth/consent/rate limit, log không chứa nội dung nhạy cảm.
- **C14-T04.** Làm chat và thẻ xác nhận dùng API miền.
- **C14-T05.** Xử lý thiếu engine, hủy request, đổi hồ sơ và context reset.
- **C14-T06.** Test action ngoài quyền, target cũ, câu mơ hồ và dữ liệu bài đọc gây lệnh giả.
- **C14-T07.** Gắn nhãn kết quả mô hình thật hoặc fixture khi demo dự phòng.

**Giới hạn và mở rộng.** Không nghe nền liên tục, không tự phát giọng mọi lúc app đóng, không AI nghe cuộc gọi. Không cần train model nền; chọn provider sau thử tiếng Việt/độ trễ/chi phí và không hứa quota miễn phí.

---

#### **C15 Bài đọc có nguồn và trải nghiệm nghe đọc**

**Màn hình chính.** S15 Bài đọc và nghe đọc. Route `reading`. Chủ gói G5.

**Điểm nâng cấp.** Một luồng chọn chủ đề, gợi ý có lý do, tóm tắt theo nguồn, đọc/nghe, lưu và phản hồi. Phù hợp cả gia đình, có bộ lọc sở thích; không mặc định cá nhân hóa từ bệnh nền.

**Tình huống cụ thể.** Một người thích cây cảnh, người khác thích văn hóa. Họ chọn chủ đề, đọc phần được phép, nghe bản tóm tắt gắn nhãn AI và mở bài gốc. Nguồn chỉ cho tiêu đề thì app không bịa tóm tắt nội dung chưa có.

**Màn hình và thành phần.** Chủ đề, danh sách nguồn/ngày, lý do gợi ý, nội dung hoặc trích đoạn được phép, tóm tắt, Nghe/Dừng, vị trí đọc, Lưu/Ẩn/Ít bài như thế này và mở nguồn.

**Thao tác và kết quả nhìn thấy.** Chọn chủ đề, đọc/nghe, lưu và phản hồi. Người dùng thấy danh sách điều chỉnh theo sở thích, mở lại đúng vị trí và phân biệt được bài gốc, trích đoạn cùng phần tóm tắt.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Nạp danh mục từ nguồn được phép hoặc bài nhóm biên soạn, giữ điều kiện dùng và phiên bản.
- **Bước 2.** Lọc/xếp hạng theo sở thích đã chọn và phản hồi, không cần model recommendation riêng.
- **Bước 3.** AI phân loại/tóm tắt chỉ phần nội dung có quyền dùng; cache theo bài/version.
- **Bước 4.** Người dùng đọc/nghe và chọn lưu phần được phép.
- **Bước 5.** Mở lại đúng vị trí; phản hồi làm thay đổi danh sách theo quy tắc giải thích được.
- **Bước 6.** Thiếu nguồn/nội dung hoặc AI lỗi thì dùng đoạn giới thiệu hợp lệ/mở gốc, không gắn summary sang bài khác.

**Trạng thái và xử lý lỗi.** Bài thiếu nguồn hoặc vượt quyền dùng không vào danh sách. Không có quyền lưu toàn văn thì không lưu toàn văn offline. Tóm tắt lỗi/rỗng/khác mã bài bị từ chối. Nguồn thay đổi phải làm cache cũ hết hiệu lực.

**Dữ liệu và ranh giới API.** `Article`, `SourcePolicy`, `ArticleVersion`, `SummaryCache`, `ReadingState` và `TopicPreference`. Nội dung nguồn được coi là dữ liệu không tin cậy đối với action AI, không được biến bài báo thành lệnh thao tác hồ sơ.

**Kỹ thuật Android:** Room FTS/Paging, WorkManager cập nhật theo phiên bản, Compose reader, `TextToSpeech` và Custom Tabs/Intent mở nguồn. Gateway AI dùng cache/giới hạn lượt; nguồn demo nhỏ khoảng 20–50 bài đã có quyền sử dụng.

**Task triển khai.** Chủ gói G5 sở hữu và thực hiện trọn vẹn 100% đầu ra dưới đây (không cắt 4 điểm hỗ trợ chéo sang G3):
- **C15-T01.** Chốt nguồn/điều kiện dùng và schema version.
- **C15-T02.** Làm bộ đọc nguồn và UI reader có chữ lớn.
- **C15-T03.** Làm topic filter, lý do gợi ý và phản hồi có thể xóa.
- **C15-T04.** Viết summary job/cache và kiểm tra mã bài.
- **C15-T05.** Làm vị trí đọc/lưu phần có quyền/TTS.
- **C15-T06.** Test mất mạng, nguồn đổi, bài không đủ nội dung và AI lỗi.

**Giới hạn và mở rộng.** Không cam kết nguồn báo thời gian thực chưa tích hợp hoặc AI kiểm chứng sự thật. Sở thích và luật xếp hạng là nền chính; dùng hồ sơ y tế để cá nhân hóa nằm ngoài cam kết.

---

#### **C16 Không gian riêng tư và vòng đời dữ liệu cá nhân**

**Màn hình chính.** S16 Không gian riêng tư. Route `privacy`. Chủ gói G1.

**Điểm nâng cấp.** Ghi chú riêng khóa sinh trắc, lựa chọn gửi AI, xóa dữ liệu và dọn phiên được thiết kế cùng vòng đời. Người dùng biết phần nào chỉ trên máy, phần nào đã chia sẻ và giới hạn thu hồi.

**Tình huống cụ thể.** Một người ghi tâm trạng riêng, vẫn chia sẻ lịch thuốc cho người nhà. Người hỗ trợ không thấy ghi chú; khi đổi tài khoản, quay lại đa nhiệm hoặc xuất PDF cũng không lộ phần riêng.

**Màn hình và thành phần.** Ghi chú/tâm trạng tự đánh giá, mở khóa, cài đặt mục đích dùng dữ liệu, xóa hội thoại/cache, quản lý phiên/thiết bị và kết quả thao tác có thể theo dõi.

**Thao tác và kết quả nhìn thấy.** Xác thực để đọc/ghi chú, khóa lại, đổi lựa chọn dữ liệu hoặc yêu cầu dọn dữ liệu. Màn hiển thị ghi chú khi được mở khóa và tiến độ/kết quả thao tác riêng tư, không chỉ cài đặt kỹ thuật.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Giải thích phần riêng tư và yêu cầu xác thực phù hợp trước mở/ghi.
- **Bước 2.** Lưu note dạng bản mã trên máy, khóa khi rời màn theo chính sách.
- **Bước 3.** Người dùng chỉnh consent theo mục đích; request tiếp theo không lấy lại ngữ cảnh đã rút.
- **Bước 4.** Xóa dữ liệu qua handler của từng miền, hiển thị thành công/lỗi/chờ, không xóa nhầm người khác.
- **Bước 5.** Đăng xuất hoặc đổi tài khoản đóng note, dọn nội dung phiên và hủy lịch không còn quyền.
- **Bước 6.** Giải thích tệp đã gửi ra ngoài không tự bị thu hồi hoặc cập nhật.

**Trạng thái và xử lý lỗi.** Hủy/thất bại sinh trắc phải giữ khóa. Thiết bị không hỗ trợ có lựa chọn credential theo chính sách đã chốt hoặc không mở tính năng, không bỏ qua xác thực. Mất khóa không được hứa phục hồi note nếu chưa có cơ chế. App xóa cache không chứng minh nhà cung cấp ngoài app đã xóa dữ liệu.

**Dữ liệu và ranh giới API.** `PrivateNote` bản mã, `UserPreference`, `DataUseConsent`, `DeletionRequest` và `SessionCleanupResult`. `PrivateNote` không được trả qua API report/AI/handoff. Consent chia sẻ hồ sơ thuộc C02; C16 cung cấp UI và quy trình dữ liệu của tài khoản.

**Kỹ thuật Android:** `BiometricPrompt`, Android Keystore, AES-GCM với nonce riêng, Room ciphertext, `FLAG_SECURE` và lifecycle. DataStore giữ preference không bí mật; các API xóa/cleanup có Auth và ownership.

**Task triển khai.** Chủ gói G1 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C16-T01.** Chốt phạm vi note và policy khóa/mở trên thiết bị mục tiêu.
- **C16-T02.** Làm mã hóa/giải mã và `BiometricPrompt` có hủy/lỗi.
- **C16-T03.** Làm note/tâm trạng cùng lifecycle khóa màn.
- **C16-T04.** Làm lựa chọn dùng AI và xóa hội thoại/cache có xác nhận.
- **C16-T05.** Tích hợp handler cleanup của các miền và đổi tài khoản.
- **C16-T06.** Test export/AI/handoff không chứa note, hủy xác thực và mất khóa.

**Giới hạn và mở rộng.** Không AI chẩn đoán sức khỏe tinh thần. Sao lưu/khôi phục note mã hóa và đồng bộ note nhiều máy là mở rộng cần thiết kế khóa riêng, không hứa tự động.

---

#### **C17 Đối chiếu đơn mới và chuyển tiếp lịch thuốc**

**Màn hình chính.** S17 Đối chiếu sau tái khám. Route `medication/transition/{changeSetId}`. Chủ gói G2.

**Điểm nâng cấp.** So sánh nguồn đơn mới với danh mục/lịch hiện hành, để người dùng đánh dấu giữ, thay đổi, dừng hoặc chưa rõ. Kết quả tạo một bản chuyển tiếp có kiểm tra phiên bản; lịch cũ không bị ghi đè từ OCR.

**Ranh giới với luồng đã có.** C03 nhập nguồn, C04 vận hành lịch. C17 có so sánh nguồn, ChangeSet và chuyển phiên bản có hiệu lực; không tính lại OCR hoặc từng alarm.

**Tình huống cụ thể.** Sau tái khám, một thuốc đổi giờ, một thuốc ngừng và một dòng chưa đọc rõ. Người dùng rà từng dòng cùng ảnh, chọn thời điểm hiệu lực và xem các lần nhắc tương lai sẽ thay đổi trước khi chốt.

**Màn hình và thành phần.** S17 Đối chiếu sau tái khám hiển thị hai cột nguồn cũ/mới, dòng chưa ghép và trạng thái khác biệt; các bước con là chọn hiệu lực, preview ảnh hưởng và xem kết quả đối soát nhắc.

**Thao tác và kết quả nhìn thấy.** Rà từng dòng theo nguồn đã có, chọn hiệu lực và chốt thay đổi. Màn cho thấy lịch nào giữ/đổi, mục còn cần hỏi lại và trạng thái đối soát nhắc; lịch sử đã ghi được giữ.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Nhận đơn đã được xác nhận từ C03 và revision hiện hành của C04; không mở công cụ đối chiếu từ bill mua.
- **Bước 2.** Gợi ý ghép theo ID catalog/thuộc tính, cho người dùng chọn hoặc để chưa rõ. Cùng hoạt chất không có nghĩa hai thuốc thay thế nhau.
- **Bước 3.** Người dùng xác nhận nội dung từ đơn/nguồn chuyên môn và lựa chọn giữ/đổi/dừng; các dòng chưa rõ chưa được áp dụng.
- **Bước 4.** Chọn hiệu lực, xem preview lịch tương lai, lần đang diễn ra và các kết quả đã ghi. App không tự xóa lần dùng quá khứ.
- **Bước 5.** Gửi ChangeSet với `baseRevision`/`requestId`. API kiểm quyền và phiên bản rồi chốt phiên bản lịch mới cùng con trỏ hiệu lực trong transaction có giới hạn số mục.
- **Bước 6.** `T02a` nhận sự kiện đối soát đặt/hủy alarm theo `scheduleVersion`; UI hiển thị đang đối soát tới khi máy xác nhận, không báo mọi nhắc đã đổi từ việc server commit.
- **Bước 7.** Nguồn thay đổi giữa lúc xem thì bắt tải lại và rà; thẻ C12 nhận biết cần rà nguồn mới.

**Trạng thái và xử lý lỗi.** Nháp, cần làm rõ, preview, conflict, đã áp dụng/chờ đối soát và hoàn tất đối soát phải tách. Offline chỉ xem nháp của chủ hồ sơ; chốt chuyển tiếp cần online. Worker thất bại giữ nhãn cần đối soát, không phục hồi lịch cũ bằng thao tác tự động.

**Dữ liệu và ranh giới API.** `MedicationChangeSet`/`Line`, `SourceRevision` và `ScheduleTransition`. G2 sở hữu; đọc `Prescription` từ C03, gọi Command API của C04 và `T02a`. Giới hạn demo tối đa 10 dòng/chuyển tiếp để đo transaction và preview.

**Kỹ thuật Android:** Room quan hệ/Flow, Compose bảng so sánh có dấu thay đổi dễ đọc, `SavedStateHandle` cho wizard, Coroutines; WorkManager unique work đối soát `scheduleVersion` và AlarmManager qua `T02a`.

**Task triển khai.** Chủ gói G2 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C17-T01.** Thiết kế ChangeSet và ma trận giữ/đổi/dừng/chưa rõ.
- **C17-T02.** Làm ghép ứng viên kèm ảnh/nguồn, không suy thuốc tương đương.
- **C17-T03.** Làm preview tác động theo hiệu lực và giữ lịch sử.
- **C17-T04.** Viết API chốt version/idempotency và xử lý bản cũ.
- **C17-T05.** Kết nối Scheduler (`T02a`) reconcile và trạng thái chưa hoàn thành ở máy.
- **C17-T06.** Test đơn sai, sửa đồng thời, retry và lịch đang diễn ra.

**Giới hạn và mở rộng.** Không phát hiện tương tác thuốc, tự giảm liều hoặc tự đề xuất dừng thuốc. Đây là công cụ nhập/đối chiếu chỉ dẫn đã có, không thay quyết định chuyên môn.

---

#### **C18 Yêu cầu trợ giúp và xác nhận người nhận trách nhiệm**

**Màn hình chính.** S18 Tôi cần hỗ trợ. Route `help/{requestId}`. Chủ gói G1.

**Điểm nâng cấp.** Một yêu cầu phát sinh được chuyển tới danh sách người liên hệ đã chọn, có người nhận trách nhiệm, thời hạn phản hồi và kết quả. C18 xử lý việc cần người hỗ trợ lúc này; C09 tiếp tục quản lý kế hoạch chăm sóc đã giao.

**Ranh giới với luồng đã có.** C09 là kế hoạch/task đã giao. C18 bắt đầu từ nhu cầu phát sinh, có recipient/claim chính và vòng đời yêu cầu; không tạo mỗi mức trợ giúp thành một tính năng.

**Tình huống cụ thể.** Người đang hồi phục cần người đến hỗ trợ lấy đồ. Họ gửi yêu cầu tới hai người thân; chỉ một người nhận chính, người còn lại thấy đã có người nhận. Nếu chưa ai nhận, app báo đúng tình trạng và mở liên hệ khác.

**Màn hình và thành phần.** S18 Tôi cần hỗ trợ gồm lý do do người dùng chọn/nhập, danh sách nhận và tiến độ; màn chi tiết hiển thị đã gửi/chưa có người nhận, người nhận chính, gọi, hủy và kết thúc.

**Thao tác và kết quả nhìn thấy.** Gửi yêu cầu, người nhận chủ động nhận trách nhiệm, hai bên liên hệ và cập nhật kết quả. Màn thể hiện chưa gửi, chưa ai nhận hoặc người nhận chính; không coi push là đã có người giúp.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Chọn loại trợ giúp và người nhận hợp lệ; preview thông tin sẽ gửi. Vị trí chỉ được lấy khi người dùng chủ động đồng ý.
- **Bước 2.** Tạo `HelpRequest` bằng mã cố định, server phát sự kiện (`T02b`) tới đối tượng đã chọn; gửi push không đồng nghĩa người kia đã xem.
- **Bước 3.** Người nhận bấm nhận trách nhiệm; transaction chỉ cho một người nhận chính theo phiên bản hiện hành.
- **Bước 4.** Người gửi thấy trạng thái, gọi C11 hoặc tạo thread C25 theo quyền; một cuộc gọi không tự hoàn tất yêu cầu.
- **Bước 5.** Sau mốc cấu hình, hệ thống thông báo chưa có người nhận hoặc đề nghị liên hệ tiếp; cần thao tác/đồng ý trước chia sẻ sang người mới.
- **Bước 6.** Người gửi/người được phép hủy hoặc kết thúc với ghi nhận kết quả; lịch sử giữ ai nhận và lúc nào.

**Trạng thái và xử lý lỗi.** Chờ gửi, chờ nhận, đã có người nhận, cần liên hệ lại, hoàn thành và hủy. Khi offline nói rõ chưa gửi được và cho dùng trình gọi hệ thống; không giả đã phát yêu cầu. Hai người nhận cùng lúc có một kết quả chính.

**Dữ liệu và ranh giới API.** `HelpRequest`, `RecipientAttempt`, `Claim` và `Resolution`; G1 sở hữu. C02 cung cấp Contact/Access, `T02b` gửi sự kiện push, C11/C25 liên hệ và C09 nhận task theo thao tác riêng.

**Kỹ thuật Android:** Compose wizard ít lựa chọn/chữ lớn, Room/Flow, notification actions qua `T02b`, Firestore listener; Location API C24 chỉ lấy vị trí khi đồng ý và Intent `ACTION_DIAL` dự phòng.

**Task triển khai.** Chủ gói G1 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C18-T01.** Chốt quyền/lý do và state machine yêu cầu.
- **C18-T02.** Làm tạo/preview/claim/cancel có idempotency.
- **C18-T03.** Làm listener và tiến độ từng người nhận, tránh coi push là receipt.
- **C18-T04.** Kết nối liên hệ/vị trí có đồng ý và đường gọi dự phòng.
- **C18-T05.** Làm mốc chưa phản hồi với sự kiện máy chủ chống lặp.
- **C18-T06.** Test claim cạnh tranh, mất mạng, hủy trước nhận và thu hồi.

**Giới hạn và mở rộng.** Không kết nối tổng đài cứu hộ, không bảo đảm có người phản hồi, không tự phát hiện té ngã hoặc phân loại cấp cứu. UI nhắc liên hệ dịch vụ phù hợp khi cần hỗ trợ khẩn, không yêu cầu chờ app.

---

#### **C19 Chuẩn bị bộ hồ sơ mang theo ngoại tuyến**

**Màn hình chính.** S19 Hồ sơ mang theo. Route `offline-packs/{profileId}`. Chủ gói G1.

**Điểm nâng cấp.** Người dùng chọn dữ liệu của chính mình, tải một bộ có manifest/version và kiểm tra đã đủ để mở khi mất mạng. Đây là thao tác chuẩn bị có tiến độ và kiểm chứng, khác đồng bộ tự động T03 và một thẻ ngắn C12.

**Ranh giới với luồng đã có.** T03 tự đồng bộ, C12 là thẻ ngắn. C19 do người dùng chuẩn bị bộ snapshot/tệp có manifest, tiến độ, dung lượng và điều kiện sẵn sàng để dùng offline.

**Tình huống cụ thể.** Trước khi đi khám ở nơi sóng yếu, người dùng tải hồ sơ của mình kèm ba ảnh đơn và bản tổng hợp. Một tệp tải lỗi khiến bộ chưa sẵn sàng; app cho tải lại phần thiếu và ghi rõ ngày chụp dữ liệu.

**Màn hình và thành phần.** S19 Hồ sơ mang theo gồm chọn dữ liệu/tệp, dung lượng dự kiến, tiến độ từng phần, kiểm tra đầy đủ, mở offline và quản lý xóa/tải lại; có nhãn snapshot cũ và ngày tạo.

**Thao tác và kết quả nhìn thấy.** Chọn phạm vi, bắt đầu tải, xử lý phần thiếu rồi mở bộ hồ sơ khi mất mạng. Người dùng thấy bộ chưa đủ/đã sẵn sàng/cũ, đọc được tài liệu đã tải và chủ động xóa bộ.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Chọn chính hồ sơ sở hữu của tài khoản đang dùng và phạm vi tài liệu; không cho tải hồ sơ người khác được chia sẻ để tránh hứa thu hồi offline.
- **Bước 2.** API kiểm ownership rồi tạo manifest mã nguồn/revision/checksum/size; không đưa `PrivateNote`, hội thoại, media cuộc gọi hoặc secret vào bộ.
- **Bước 3.** Người dùng xác nhận dung lượng, tải trên mạng phù hợp; mỗi phần có mã/tệp tạm riêng và được mã hóa theo helper C16.
- **Bước 4.** Đứt mạng hoặc process chết thì WorkManager tiếp tục theo tệp đã xác minh, không coi phần tải dở là hợp lệ.
- **Bước 5.** Chỉ đánh dấu sẵn sàng khi đủ manifest và checksum; mở offline bằng dữ liệu snapshot với thời điểm/nguồn, không coi là dữ liệu trực tiếp.
- **Bước 6.** Có mạng thì kiểm tra version nguồn, đề nghị tạo bộ mới; không âm thầm trộn tệp từ hai version.
- **Bước 7.** Người dùng xóa bộ hoặc logout/đổi tài khoản làm khóa và dọn tệp; thiếu bộ khi khẩn cấp không được nói đã có dữ liệu.

**Trạng thái và xử lý lỗi.** Đang chuẩn bị, đang tải, tạm chờ mạng, lỗi/thiếu tệp, sẵn sàng, cũ và đã xóa. Hết dung lượng phải dừng có lý do. Demo tối đa 20 tệp/50 MB cho mỗi bộ, 1 bộ đang dùng/hồ sơ; verify từng tệp và publish manifest cuối.

**Dữ liệu và ranh giới API.** `OfflinePack`, `PackManifest`, `PackItem` và `DownloadCheckpoint`; G1 sở hữu. C01/C02 kiểm ownership/tài liệu, C06 xuất DTO snapshot, C16 cung cấp encrypted-file helper. T03 không sở hữu quyết định tải/manifest UI.

**Kỹ thuật Android:** WorkManager unique work/constraints và WorkInfo progress [31], Room transaction, Coroutines IO, app-private files, Keystore AES-GCM qua C16, SHA-256 kiểm tính toàn vẹn; Compose trình bày tiến độ và lỗi theo phần.

**Task triển khai.** Chủ gói G1 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C19-T01.** Chốt whitelist dữ liệu/ownership và manifest có version.
- **C19-T02.** Làm chọn phạm vi/dung lượng và kiểm không chứa phần riêng.
- **C19-T03.** Làm tải từng tệp, kiểm hash và checkpoint chống lặp.
- **C19-T04.** Làm đọc snapshot offline, nhãn nguồn và publish hoàn chỉnh.
- **C19-T05.** Làm phát hiện cũ, thay bộ nhất quán và xóa/cleanup.
- **C19-T06.** Test kill process, mất mạng, thiếu dung lượng, hash sai và đổi tài khoản.

**Giới hạn và mở rộng.** Không sao lưu toàn hệ thống, không cho xuất gói để chuyển tài khoản, không hứa khôi phục khi mất khóa/mất máy. C12 vẫn là thẻ ngắn; bộ ngoại tuyến không vượt được khóa điện thoại.

---

#### **C20 Mục tiêu sinh hoạt và đánh giá tiến độ theo giai đoạn**

**Màn hình chính.** S20 Mục tiêu và tiến độ. Route `goals/{profileId}`. Chủ gói G3.

**Điểm nâng cấp.** Người dùng đặt mục tiêu định lượng do mình chọn, liên kết bằng chứng ghi nhận và xem tiến độ theo tuần. C20 có phép tổng hợp/phiên bản mục tiêu; C07 giữ bản đo, C09 giữ việc giao cho người khác.

**Ranh giới với luồng đã có.** C07 sở hữu dữ liệu thực, C09 sở hữu task giao người. C20 là mô hình mục tiêu định lượng và phép tổng hợp theo version/giai đoạn, không phải một nhật ký theo đối tượng khác.

**Tình huống cụ thể.** Một người tự chọn đi bộ theo số bước phù hợp với mình, người khác muốn ghi thói quen ngủ. Họ chọn chỉ số, ngày áp dụng và xem dữ liệu thực đã ghi; mục tiêu đổi từ tuần sau không sửa thành tích các tuần trước.

**Màn hình và thành phần.** S20 Mục tiêu và tiến độ gồm kế hoạch theo giai đoạn, mục tiêu/đơn vị, đường tiến độ, ngày thiếu dữ liệu và danh sách bằng chứng; có bước xem trước khi đổi kế hoạch.

**Thao tác và kết quả nhìn thấy.** Đặt mục tiêu, chọn giai đoạn, mở bằng chứng và đổi mục tiêu tương lai. Màn hiện tiến độ theo dữ liệu đã ghi, phần thiếu và lịch sử mục tiêu; không tự tạo chỉ định điều trị.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Chọn chỉ số được hỗ trợ và mục tiêu do người dùng nhập; không sinh mục tiêu điều trị hoặc bài phục hồi bằng AI.
- **Bước 2.** Chọn khoảng áp dụng, nhịp tổng hợp theo ngày/tuần và nguồn được tính; lưu `GoalVersion`.
- **Bước 3.** Đọc dữ liệu C07 theo quyền/đơn vị; khử trùng ID nguồn, xử lý ngày và thời lượng qua nửa đêm.
- **Bước 4.** Vẽ tiến độ và khoảng chưa có dữ liệu; người dùng mở từng bằng chứng, phân biệt nhập tay với cảm biến.
- **Bước 5.** Điều chỉnh mục tiêu cho tương lai bằng preview; mốc cũ gắn phiên bản cũ, không đổi mẫu số để làm đẹp lịch sử.
- **Bước 6.** Kết thúc giai đoạn, xem tổng hợp và chọn xuất qua C06 hoặc chia sẻ phạm vi C02; sửa/xóa nguồn làm tiến độ được tính lại có nhãn.

**Trạng thái và xử lý lỗi.** Nháp, hoạt động, tạm dừng, kết thúc và thiếu nguồn. Không có bản ghi không được mặc định là bằng không/không tuân thủ. Không cộng nước/bước/giấc ngủ cùng đơn vị; không dùng số đo riêng tư ngoài phạm vi.

**Dữ liệu và ranh giới API.** `SelfCareGoal`, `GoalVersion`, `GoalPhase`, `ProgressProjection` và `EvidenceLink`. G3 sở hữu mục tiêu; số thực vẫn do C07 cung cấp, không copy thành nhật ký mới. Demo giới hạn ba kiểu tổng hợp: số bước, lượng nước do người dùng nhập và thời lượng ngủ.

**Kỹ thuật Android:** Room aggregate theo thời gian và version, `java.time`, Flow, Compose Canvas cho tiến độ và khoảng trống, Navigation tới bằng chứng; WorkManager tính lại sau sync.

**Task triển khai.** Chủ gói G3 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C20-T01.** Thiết kế `GoalVersion` và ba quy tắc tổng hợp có đơn vị.
- **C20-T02.** Làm wizard mục tiêu/giai đoạn và validator.
- **C20-T03.** Viết aggregate khử trùng, ngày/múi giờ và bằng chứng nguồn.
- **C20-T04.** Làm đồ thị, drill-down và nhãn dữ liệu thiếu.
- **C20-T05.** Làm preview sửa tương lai, pause/resume và kết thúc.
- **C20-T06.** Test nguồn sửa/xóa, ngủ qua ngày, quyền thay đổi và target thay phiên bản.

**Giới hạn và mở rộng.** Không kê chương trình phục hồi chức năng hoặc tự đặt ngưỡng sức khỏe. Chỉ theo dõi mục tiêu người dùng cung cấp; tích hợp thiết bị/Health Connect vẫn là mở rộng.

---

#### **C21 Sổ tiêm chủng và đối soát lịch sử thực hiện**

**Màn hình chính.** S21 Sổ tiêm chủng. Route `vaccination/{profileId}`. Chủ gói G2.

**Điểm nâng cấp.** Một sổ chứng từ dùng cho mọi độ tuổi, đối chiếu mũi đã ghi với kế hoạch do người dùng cung cấp. Nhắc hẹn, chứng nhận đã thực hiện, hoãn và sửa sai có nguồn riêng; không lấy một lịch hẹn làm bằng chứng đã tiêm.

**Ranh giới với luồng đã có.** Mở rộng GF022 thành một sổ có chứng từ/đối soát/hẹn theo nguồn. Dữ liệu tiêm rút khỏi C08 và chỉ còn một chủ là G2 (cùng cụm Thuốc – Lịch – Kho – Nhắc giờ cục bộ), không đếm hai sổ người lớn/trẻ em.

**Tình huống cụ thể.** Gia đình nhập ảnh sổ cũ và giấy mới có cùng một mũi. Người dùng đối chiếu sản phẩm/ngày/cơ sở trước chọn cùng bản ghi hoặc hai lần khác nhau, rồi lên lịch theo giấy hẹn đã có.

**Màn hình và thành phần.** S21 Sổ tiêm chủng có timeline mũi thực hiện, ảnh nguồn, màn đối chiếu nghi trùng và kế hoạch hẹn theo đợt; các thành viên dùng chung màn, không tách theo trẻ/người lớn.

**Thao tác và kết quả nhìn thấy.** Nhập chứng từ, xử lý nghi trùng, đặt/hoãn hẹn theo nguồn rồi liên kết ghi nhận thực hiện. Màn phân biệt rõ hẹn dự kiến và bản ghi đã thực hiện, cho mở giấy tờ đi kèm.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Nhập chứng từ theo thông tin thực có; liên kết ảnh C01 và giữ trường chưa rõ.
- **Bước 2.** So sánh các trường ngày/sản phẩm/số lô nếu có để gắn nghi trùng; người dùng quyết định, hệ thống không tự xóa.
- **Bước 3.** Tạo kế hoạch/hẹn từ chỉ dẫn có nguồn; số thứ tự mũi do người dùng xác nhận, không tự suy phác đồ.
- **Bước 4.** Đổi/hoãn hẹn cập nhật Scheduler (`T02a`) nhưng giữ lịch sử; ngày dự kiến và ngày thực hiện là hai trường khác nhau.
- **Bước 5.** Sau khi có chứng từ thực hiện, liên kết hẹn và bản ghi, xác nhận hoặc bổ sung còn thiếu.
- **Bước 6.** Chọn khoảng xuất sổ qua Report API và đọc nhãn dữ liệu tự khai báo; sửa sai giữ revision.

**Trạng thái và xử lý lỗi.** Dự kiến, hoãn, đã có ghi nhận và cần đối chiếu. Trùng gần đúng chỉ cảnh báo. Không có chứng từ không được app khẳng định đã tiêm, và dữ liệu tự nhập không biến thành xác nhận của cơ sở y tế.

**Dữ liệu và ranh giới API.** `VaccinationRecord`, `VaccinationPlan`, `PlannedDose` và `DuplicateReview`; **G2 sở hữu**. GF022 và `VaccinationEvent` từ C08 chuyển sang đây; C08 (G3) chỉ là nơi mở/lấy DTO qua contract. C06 xuất báo cáo, `T02a` nhắc cục bộ, C01 giữ tài liệu.

**Kỹ thuật Android:** Room quan hệ/transaction và Flow, Compose timeline/bảng đối chiếu, DatePicker/`java.time`, CameraX/Photo Picker qua Document API, Scheduler (`T02a`)/WorkManager dùng chung và `PdfDocument` qua C06.

**Task triển khai.** Chủ gói G2 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C21-T01.** Chuyển nguồn `VaccinationEvent` từ C08 về một schema chủ tại G2.
- **C21-T02.** Làm nhập chứng từ, trường thiếu và so khớp nghi trùng.
- **C21-T03.** Làm kế hoạch/mũi hẹn theo nguồn, đổi/hoãn có version.
- **C21-T04.** Làm liên kết ghi nhận thực hiện và correction có dấu.
- **C21-T05.** Làm DTO/timeline và xuất sổ theo quyền.
- **C21-T06.** Test nhắc khác thực hiện, nhập lặp, chứng từ thiếu và thu hồi.

**Giới hạn và mở rộng.** Không tự khuyến nghị loại vaccine, phác đồ, khoảng cách hoặc kết luận đủ/thiếu theo chuyên môn. Lịch trong app là thông tin người dùng cung cấp, không thay sổ/cơ sở y tế.

---

#### **C22 Đặt mượn và bàn giao thiết bị chăm sóc dùng chung**

**Màn hình chính.** S22 Thiết bị đang ở đâu. Route `assets/{householdId}`. Chủ gói G4.

**Điểm nâng cấp.** Thiết bị tái sử dụng có lịch đặt, tình trạng và lần bàn giao, khác thuốc tiêu hao ở C05. Mỗi lần mượn/hoàn trả gắn người giữ và bằng chứng, tránh hai người cùng nhận một thiết bị vào một khoảng giờ.

**Ranh giới với luồng đã có.** C05 quản lý thuốc tiêu hao. C22 quản lý thiết bị tái sử dụng có interval mượn/trả, quyền giữ và tình trạng; không copy ledger thuốc.

**Tình huống cụ thể.** Gia đình có một máy đo huyết áp và một xe lăn. Người nhà đặt thời gian mang sang phòng khác, quét nhãn nội bộ để nhận và chụp tình trạng khi trả; thiết bị báo hỏng bị chặn đặt mới.

**Màn hình và thành phần.** S22 Thiết bị đang ở đâu gồm danh sách khả dụng/lịch theo thiết bị, đặt mượn, nhận/trả, ảnh tình trạng và quét QR nội bộ; màn con là xử lý lịch chồng hoặc ngừng phục vụ.

**Thao tác và kết quả nhìn thấy.** Chọn khung mượn, xác nhận đúng thiết bị, ghi bàn giao và trả. Màn cho biết ai đang giữ, khi nào dự kiến trả, chỗ đặt bị trùng và thiết bị đang cần kiểm tra.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Đăng ký thiết bị, nhãn nội bộ và tình trạng; chỉ quản lý sự hiện diện/vận hành do người dùng khai báo.
- **Bước 2.** Chọn khung mượn; API transaction kiểm tra interval và trạng thái thiết bị.
- **Bước 3.** Đến giờ, quét QR nội bộ hoặc nhập mã, xác nhận đúng thiết bị/người nhận; QR không chứa hồ sơ sức khỏe và không tự cấp quyền.
- **Bước 4.** Ghi bàn giao, ảnh/ghi chú tình trạng và người giữ; đổi người giữ phải qua sự kiện bàn giao.
- **Bước 5.** Trả thiết bị và ghi trạng thái sẵn sàng/cần kiểm tra; khi báo hỏng, chặn đặt mới và xử lý các lượt đã có bằng thông báo rõ.
- **Bước 6.** Hủy/gia hạn kiểm tra lại các lượt sau; người đến muộn không tự chiếm lịch của người khác.

**Trạng thái và xử lý lỗi.** Khả dụng, đã đặt, đang mượn, cần kiểm tra và ngừng phục vụ. Offline cho soạn nháp nhưng chưa giữ chỗ; nhận/trả cần online trong demo. Hủy/gia hạn giữ `requestId`, không giải phóng nhầm lượt.

**Dữ liệu và ranh giới API.** `CareAsset`, `AssetReservation`, `CustodyEvent` và `ConditionReport`; G4 sở hữu. C05 không quản lý vật có thể cho mượn; C01 cung cấp tệp, C02 quyền và `T02a`/`T02b` nhắc/push. Demo 3–5 thiết bị gắn nhãn QR nhóm tự chuẩn bị.

**Kỹ thuật Android:** CameraX và ML Kit Barcode Scanner đọc QR [32], Compose lịch/biểu mẫu, Room/Flow; Firestore transaction khóa interval theo thiết bị/ngày và WorkManager đối soát trạng thái.

**Task triển khai.** Chủ gói G4 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C22-T01.** Thiết kế asset/custody và phạm vi quyền không chứa dữ liệu bệnh.
- **C22-T02.** Làm lịch đặt có khóa interval, hủy/gia hạn.
- **C22-T03.** Làm quét QR/nhập mã và xác nhận nhận/trả.
- **C22-T04.** Làm bằng chứng tình trạng và chuyển người giữ.
- **C22-T05.** Làm trạng thái ngừng phục vụ/ảnh hưởng lịch sau.
- **C22-T06.** Test hai người đặt, qua ngày, mã sai, gửi lại và thiết bị hỏng.

**Giới hạn và mở rộng.** Không điều khiển hay đọc số đo từ thiết bị y tế; không chứng nhận thiết bị đã được hiệu chuẩn/vệ sinh. Chỉ theo dõi tình trạng do người dùng khai báo, không hứa an toàn chuyên môn. Mỗi lượt demo tối đa 24 giờ, khóa tối đa hai ngày UTC liên quan, một thiết bị/lượt; chưa tối ưu lịch nhiều tháng.

---

#### **C23 Xử lý vắng ca và chuyển giao người hỗ trợ**

**Màn hình chính.** S23 Ca cần người thay. Route `shifts/replacement/{requestId}`. Chủ gói G4.

**Điểm nâng cấp.** Sau khi một lịch hỗ trợ đã có hiệu lực, việc vắng/đổi người được xử lý bằng hồ sơ thay ca, chấp nhận và bàn giao. C10 sở hữu lịch gốc; C23 giải quyết ngoại lệ, không sao chép màn thêm/sửa ca.

**Ranh giới với luồng đã có.** C10 đặt lịch/đợt gốc. C23 giải quyết vắng sau khi chốt, nhận đề nghị và chuyển ca/quyền/bàn giao nhất quán; không đếm lại màn sửa ca.

**Tình huống cụ thể.** Người hỗ trợ báo không đến được một buổi. Gia đình gửi đề nghị cho hai người đã được mời, chọn một người phù hợp và xem việc/quyền cần chuyển. Người mới chỉ được nhận sau khi các bên chốt cùng phiên bản.

**Màn hình và thành phần.** S23 Ca cần người thay gồm danh sách ca bị ảnh hưởng, yêu cầu thay, ứng viên đã có quan hệ, đề xuất và bản xem trước chuyển giao; có màn theo dõi còn trống và lịch sử.

**Thao tác và kết quả nhìn thấy.** Đề nghị người thay, rà người nhận lời và chốt chuyển giao. Màn hiển thị người giữ ca mới, phần còn chờ bàn giao hoặc ca chưa tìm được người; việc/quyền đổi có dấu vết.

**Luồng chính.** Các bước cùng một hành trình, không tách theo tuổi hoặc vai trò để tính thêm tính năng.
- **Bước 1.** Tạo `ReplacementRequest` từ một ca C10 có hiệu lực; ghi phần thời gian cần thay và thông báo đầu mối.
- **Bước 2.** Chọn ứng viên từ nhóm được mời và đủ phạm vi đồng ý; không mở tìm người công khai.
- **Bước 3.** Ứng viên xem đề nghị và chấp nhận/từ chối; một đề nghị nhận lời chưa tự thay người giữ ca.
- **Bước 4.** Gia đình rà kế hoạch chuyển giao và các task chưa xong, xác nhận cùng revision; server kiểm tra lại chồng giờ xuyên gia đình.
- **Bước 5.** Chốt bằng transaction C10: ca cũ bị đánh dấu phần thay, ca mới và quyền theo khoảng giờ được thiết lập nhất quán. Trong demo chỉ thay toàn bộ một ca, không chia nhỏ interval.
- **Bước 6.** C09 tạo bản bàn giao để người mới chủ động nhận; quyền mới không tự cho xem toàn bộ quá khứ. C11 ngắt quyền gọi không còn hợp lệ.
- **Bước 7.** Hủy hoặc không tìm được người thì ca ghi chưa có người thay, không giả đã có người chăm sóc.

**Trạng thái và xử lý lỗi.** Chờ tìm, có đề nghị, chờ chốt, đã thay, hủy và chưa có người. Chốt offline bị chặn. Mỗi ca chỉ có một replacement commit; đề nghị cũ hết hiệu lực khi revision đổi. Không tự suy người đến/đã chăm sóc từ lịch. Transaction chốt ca và grant trong cùng Firestore; chuyển task/nhắc/RTC là tác vụ theo `transitionId` có retry và trạng thái chờ. Không tuyên bố một transaction bao trùm cả dịch vụ RTC và điện thoại.

**Dữ liệu và ranh giới API.** `ReplacementRequest`, `ReplacementOffer` và `TransitionReceipt`; G4 sở hữu. C10 cung cấp `replaceShift` transaction và authority epoch, C02 cập nhật grant, C09 bàn giao và C11 đối soát call. Không có ledger lịch ca thứ hai.

**Kỹ thuật Android:** Compose stepper/so sánh người-giờ-việc, Room draft/Flow, Firestore listener; API transaction theo `requestId`/`baseRevision`. WorkManager nhận sự kiện chuyển giao, `T02a`/`T02b` thông báo có mã nguồn.

**Task triển khai.** Chủ gói G4 sở hữu và chịu trách nhiệm toàn bộ đầu ra dưới đây:
- **C23-T01.** Thiết kế state machine thay ca và điều kiện các bên chốt.
- **C23-T02.** Làm tạo yêu cầu/offer/accept với cùng revision.
- **C23-T03.** Viết chuyển ca/quyền trong API C10, kiểm tra trùng và idempotency.
- **C23-T04.** Làm preview task/phạm vi lịch sử sẽ chia sẻ.
- **C23-T05.** Kết nối receipt bàn giao, nhắc và call revoke.
- **C23-T06.** Test hai người được chọn, hủy cạnh tranh, người thay bận và không tìm được ai.

**Giới hạn và mở rộng.** Cam kết thay toàn bộ một ca trong nhóm được mời, không làm sàn lao động, tính lương/phạt hay giải quyết tranh chấp. Chia nhỏ/ghép nhiều ca tự động là mở rộng.

---

#### **C24 Chia sẻ vị trí có thời hạn và tìm nhau trên bản đồ**

**Màn hình chính.** S24 Bản đồ gia đình và người chăm sóc. Route `location-sharing`. Chủ gói G5. Màn con gồm chọn người nhận/thời hạn, xem phiên và chọn điểm hẹn.

**Điểm nâng cấp.** Người dùng gửi vị trí một lần hoặc tự bật phiên chia sẻ 15/30/60 phút cho những người đã chọn. Người nhận xem bản đồ ngay trong Glueck, biết điểm nào còn mới, điểm nào đã cũ, có thể gọi hoặc mở Google Maps để chỉ đường. Đây là quản lý một phiên chia sẻ có vòng đời và quyền riêng, không chỉ một nút gửi link.

**Tình huống cụ thể.** Một người trẻ đi tái khám gửi vị trí cho người nhà đến đón; người chăm sóc từ xa có thể chia sẻ vị trí của chính mình khi đến hỗ trợ. Người nhận xem điểm cập nhật và gọi qua C11/C25. Có mặt trên bản đồ không đồng nghĩa đã đến hay đã thực hiện chăm sóc.

**Ranh giới và quyền.** Chỉ tài khoản đang dùng được bật chia sẻ vị trí của chính thiết bị đó; không có quyền bật GPS của người khác. Quyền xem hồ sơ y tế, thành viên kênh chat và quyền xem vị trí là ba phạm vi độc lập. Người chăm sóc chỉ nhận khi được chọn và còn quan hệ hỗ trợ hợp lệ. Không suy vị trí của hồ sơ trẻ em từ điện thoại phụ huynh; nhãn luôn là người/thiết bị đang chia sẻ.

**Màn hình và thành phần.** Bản đồ Google Maps nhúng với marker tên người, vòng độ chính xác và thẻ thời điểm cập nhật; danh sách người đang chia sẻ; bộ chọn người nhận/thời hạn; nút Gửi một lần/Bắt đầu/Dừng; thẻ phiên đang chạy; chọn điểm hẹn; Mở Google Maps; Gọi/Nhắn tin. Chế độ chữ lớn có danh sách địa điểm bên dưới bản đồ.

**Thao tác và kết quả nhìn thấy.** Chọn người nhận, xem trước vị trí và xác nhận. Người gửi thấy phiên còn bao lâu và đã dừng hay chưa; người nhận thấy đúng các phiên được cấp, tọa độ, độ chính xác và thời gian. Mất GPS/mạng hiển thị vị trí lần cuối có nhãn cũ; không chạy marker giả để làm như đang di chuyển.

**Luồng chính.**
- **Bước 1.** Chọn chia sẻ một lần hoặc có thời hạn; giải thích mục đích rồi xin quyền khi dùng. Nếu chỉ được vị trí gần đúng, hiển thị tương ứng; nếu từ chối, cho đặt ghim thủ công có nhãn hoặc nhắn tin, không làm như có GPS.
- **Bước 2.** Lấy điểm có độ mới và độ chính xác, cho xem trước. Gửi một lần tạo thẻ snapshot có mốc giờ, không tự cập nhật về sau. Điểm hẹn do người dùng đặt là một loại dữ liệu khác điểm GPS.
- **Bước 3.** Với phiên liên tục, API kiểm người gửi/người nhận, giờ máy chủ và thời hạn; chỉ sau khi xác nhận mới khởi động location Foreground Service từ Activity đang hiển thị. Có thông báo thường trực và nút Dừng. Không yêu cầu quyền theo dõi nền thường trực trong phạm vi demo.
- **Bước 4.** FusedLocationProvider gửi điểm theo khoảng thời gian/khoảng dịch chuyển, không hứa chu kỳ cố định. Giới hạn demo tối đa 3 phiên đang xem, một phiên phát trên thiết bị; giảm tần suất khi không di chuyển, không lưu toàn bộ lịch sử đường đi.
- **Bước 5.** Người nhận mở màn bản đồ bằng listener, chọn một marker, xem thời gian/độ chính xác và thẻ người gửi. Dùng Location API (`LocationShareContract`) của C24 để đính kèm thẻ vào kênh C25 (G3); gửi thẻ không tự cấp thêm quyền cho cả kênh.
- **Bước 6.** Chọn Mở Google Maps để xem điểm hoặc chỉ đường bằng Maps URL/Intent [36]. Đây là điểm tại lúc mở, không mang phiên live sang Google Maps. Khi gửi URL ra ngoài app phải xác nhận riêng và nêu rằng bản sao tọa độ không thể bị Glueck thu hồi.
- **Bước 7.** Dừng, hết hạn, đăng xuất hoặc thu hồi quan hệ hỗ trợ làm API từ chối đọc/ghi tiếp. Client xóa marker/chi tiết khỏi phiên; kiểm quyền lại khi quay về app. Máy mất mạng không được coi là đã báo dừng tới máy chủ; thời hạn máy chủ vẫn chặn truy cập. Không thể xóa trí nhớ/ảnh chụp hay bản sao đã nhận.
- **Bước 8.** Khi process bị hủy, máy khởi động lại hoặc quyền GPS bị tắt, không tự bật theo dõi trở lại. Phiên hiển thị ngừng cập nhật, người dùng chủ động mở và xác nhận để tiếp tục nếu còn hạn. Không hứa hoạt động khi force-stop.

**Trạng thái và xử lý lỗi.** Chưa chia sẻ, lấy vị trí, đang chia sẻ, vị trí cũ, mất quyền, đang dừng, đã dừng và hết hạn. Lỗi tải bản đồ vẫn cho đọc thẻ tọa độ/giờ và mở Google Maps; chỉ đường từ Google Maps không phải chức năng dẫn đường tự xây trong Glueck.

**Dữ liệu và ranh giới API.** `LocationShareSession`, `LocationRecipientGrant`, `LastLocation` và `MeetingPoint` do G5 sở hữu; không gửi GPS vào dữ liệu hồ sơ, AI hoặc payload FCM. API `createSession`/`updatePoint`/`stopSession`/`getVisibleSessions` (`LocationShareContract`) dùng token, revision, sequence và thời hạn; điểm đến muộn không ghi đè điểm mới. G4 cung cấp quan hệ/quyền; **G3 (C25)** giữ message tham chiếu `shareId`; G1 cung cấp C11. Người nhận cần online; không đưa vị trí được chia sẻ vào bộ ngoại tuyến C19.

**Kỹ thuật Android:** `FusedLocationProviderClient`; Activity Result API cho quyền coarse/fine; location Foreground Service và notification action Dừng [37]; Maps SDK for Android với Maps Compose, Marker/Circle/camera state [35]; Firestore listener; Room lưu trạng thái phiên của chính mình; Coroutines/Flow và `ACTION_VIEW` với Maps URL. WorkManager chỉ dọn/đối soát, không dùng để phát GPS liên tục.

**Task triển khai.** G5 sở hữu màn, entity, repository và Location API (`LocationShareContract`). G4 cung cấp phạm vi quyền qua `AccessChecker`; G3 nhận hợp đồng `shareId` để hiển thị/gửi thẻ chat trong C25, không tự thu thập GPS:
- **C24-T01.** Thiết kế phiên, grant và kiểm hạn bằng giờ máy chủ; xử lý điểm đến sai thứ tự.
- **C24-T02.** Làm màn xem trước, chọn người nhận/thời hạn và xử lý quyền gần đúng/từ chối.
- **C24-T03.** Tích hợp `FusedLocationProvider` và location service, nút Dừng, lifecycle và trạng thái cũ.
- **C24-T04.** Làm bản đồ nhiều marker, độ chính xác, danh sách dễ đọc và điểm hẹn.
- **C24-T05.** Cung cấp hợp đồng thẻ `shareId` cho C25 (G3), Google Maps URL và xác nhận khi chia sẻ ra ngoài.
- **C24-T06.** Làm kết thúc/thu hồi/cleanup, hạn mức cập nhật và theo dõi chi phí ghi dữ liệu.

**Giới hạn và mở rộng.** Bản đồ nhúng cần cấu hình Maps project/API key, giới hạn key và ngân sách. Demo chia sẻ có thời hạn từ thao tác chủ động; không giám sát 24/7, tự phát hiện tai nạn, cảnh báo đi lạc/geofencing, tính ETA hoặc ghi hành trình. Các phần này là Mở rộng, không tính vào cam kết. Dữ liệu vị trí demo dùng thành viên đồng ý hoặc bộ phát tọa độ giả có nhãn rõ.

---

#### **C25 Kênh trò chuyện gia đình và chăm sóc trong ứng dụng**

**Màn hình chính.** S25 Kênh trò chuyện. Route `channels/{channelId}`. **Chủ gói G3**. Màn con gồm danh sách kênh, chi tiết thành viên, xem media và chọn ngữ cảnh đính kèm.

**Điểm nâng cấp.** Có ba loại kênh dùng cùng một engine nhắn tin: nhóm gia đình, trò chuyện 1–1 giữa hai người có quan hệ được chấp nhận, và nhóm chăm sóc theo đợt/hồ sơ. Người được chăm sóc nói chuyện trực tiếp với người chăm sóc, người nhà trao đổi với nhau ngay trong app. Loại kênh là biến thể quyền, không tính thành ba chức năng riêng.

**Ranh giới với luồng đã có.** Gom toàn bộ nhắn tin theo vụ việc trước đây của C19 về C25 và tách hẳn khỏi miền Thuốc (G2) cũng như WebRTC (G1); một kênh có thể gắn yêu cầu, lần khám hoặc nhiệm vụ để giữ ngữ cảnh. C11 (G1) là engine gọi âm thanh/video duy nhất; C25 mở C11 cho một người được chọn qua interface `CallLauncher` và ghi thẻ kết quả cuộc gọi. C24 (G5) cung cấp vị trí qua `LocationShareContract`, C09 (G4) vẫn sở hữu tiến độ và bàn giao. Chat không tự ghi đã uống/hoàn thành việc.

**Tình huống cụ thể.** Gia đình có một kênh chung và một kênh chăm sóc riêng chỉ gồm người cần thiết. Người trẻ đang phục hồi gửi ảnh đơn đã được phép, người hỗ trợ gửi đoạn thoại; hai người bấm gọi video ngay trong kênh, trao đổi rồi trở về đúng cuộc hội thoại. Người chăm sóc ngoài gia đình không tự thấy kênh chung hoặc toàn bộ hồ sơ.

**Màn hình và thành phần.** Danh sách kênh có tin cuối/số chưa đọc; khung tin với ảnh đại diện và giờ; soạn chữ, đính ảnh, quay/chọn video ngắn, ghi âm/nghe lại, trả lời theo tin; thẻ tài liệu/công việc/vị trí; tìm tin chữ; nút gọi thoại/video; thành viên và phạm vi; trạng thái gửi và đã đọc; nút tắt thông báo/rời kênh theo quyền.

**Thao tác và kết quả nhìn thấy.** Tạo/chọn kênh, chọn người tham gia hợp lệ, gửi chữ/ảnh/video/thoại, xem tiến độ tải và gửi lại phần lỗi. Bấm thẻ vị trí để mở bản đồ C24, bấm video call để vào giao diện media thật C11 rồi quay lại chat. Người dùng nhìn thấy tin nào chưa gửi, đã lưu máy chủ, ai đã đọc tới đâu và lời mời gọi nhỡ; không dùng trang web hoặc app gọi bên ngoài thay cuộc gọi trong Glueck.

**Luồng chính.**
- **Bước 1.** Tạo nhóm gia đình hoặc chọn người để nhắn 1–1; lời mời phải được chấp nhận, không tìm người lạ công khai. Với kênh chăm sóc, C02/C10 xác định người, thời hạn và mục đích; thêm người phải được người có quyền xác nhận.
- **Bước 2.** Mở kênh tải trang tin mới nhất, phân trang ngược và đưa về tin chưa đọc; read cursor tăng đơn điệu. Thành viên mới mặc định chỉ xem từ thời điểm vào, không tự nhận toàn bộ lịch sử; không có cộng đồng công khai.
- **Bước 3.** Soạn tin chữ hoặc media. Ảnh qua Photo Picker/CameraX; đoạn thoại tối đa 60 giây; video quay/chọn tối đa 30 giây và 20 MB; ảnh tối đa 5 MB. Cho xem/nghe lại, hủy trước gửi; file vượt giới hạn bị báo rõ, không hứa chuyển mã mọi định dạng.
- **Bước 4.** Lưu nháp và `clientMessageId` trước upload; WorkManager tải tệp có progress/retry, API xác minh quyền khi commit. Cùng `messageId` gửi lại không tạo hai tin; trạng thái chờ gửi/đang tải/gửi lỗi/đã lưu máy chủ tách với đã đọc. Khi hết quyền không âm thầm gửi nháp sau đó.
- **Bước 5.** Đính tài liệu hoặc ngữ cảnh bằng tham chiếu và bản xem trước tối thiểu. Server kiểm từng người nhận đối với dữ liệu y tế; nếu kênh có người không đủ quyền thì từ chối thẻ đó và gợi ý chọn đúng kênh, không tự mở quyền. Tệp tự tải vào chat phải được người gửi xem và xác nhận đối tượng nhận.
- **Bước 6.** Chọn Vị trí để mở C24 chọn người nhận và xác nhận; tin chứa `shareId`, giờ và loại snapshot/live. Người không có grant chỉ thấy thẻ không khả dụng; hết hạn không giữ tọa độ live trong preview hoặc thông báo.
- **Bước 7.** Chọn người ở đầu kênh hoặc trong danh sách thành viên rồi gọi thoại/video qua C11 (`CallLauncher`). Nhóm chat hỗ trợ gọi 1–1 giữa hai người; không hứa video call nhiều người. C11 kiểm `canCall`/ca, xử lý bận, đến/đi và kết thúc; C25 chỉ nhận `callId`/trạng thái từ backend để hiện thẻ gọi, không tự tạo lịch sử bằng client.
- **Bước 8.** Tìm tin chữ trong phần lịch sử được phép đã tải, lọc media, mở ảnh/video và trả lời đúng tin. Playback dừng khi vào cuộc gọi; không đọc to/ghi âm chồng lên RTC. Tìm kiếm toàn bộ lịch sử trên server là Mở rộng.
- **Bước 9.** Rời kênh hoặc thu hồi/hết đợt khóa listener, truy cập tệp và quyền gửi; dọn cache thuộc kênh. Kiểm lại khi mở app/push. Thông báo (`T02b`) chỉ chứa mã kênh/tin và nội dung chung; không hiện đơn thuốc/GPS trên màn khóa. Không tuyên bố thu hồi được tệp mà người nhận đã xuất ra ngoài.

**Trạng thái và xử lý lỗi.** Kênh chờ nhận lời, hoạt động, hết hạn, đã rời; tin nháp, tải, chờ commit, lỗi và đã lưu; call bận/nhỡ/kết thúc lấy từ C11. Người được chia sẻ cần online để xác minh, có thể soạn nháp khi mất mạng nhưng chưa gửi. Kênh gia đình không kéo dài quyền của kênh chăm sóc.

**Dữ liệu và ranh giới API.** `Channel`, `ChannelMembership`, `CareContextLink`, `Message`, `AttachmentLink` và `ReadCursor` thuộc **G3**; API `createChannel`/`inviteMember`/`sendMessage`/`listMessages`/`advanceReadCursor` dùng token/`requestId`. Attachment giữ Storage `objectId` và được đọc qua Auth/Rules hoặc proxy kiểm quyền từng request; không dùng public download URL dài hạn. C25 chỉ phụ thuộc 3 contract nhỏ đóng băng sớm: **G4** cung cấp `AccessChecker` (grant/`canCall`/thời hạn) và `T02b` push; **G1** cung cấp `Document API` và `CallLauncher` (C11 `createCall`/`acceptCall`/`endCall`); **G5** cung cấp `LocationShareContract` (C24). C25 chỉ tham chiếu dữ liệu nguồn, không nhân bản hồ sơ y tế.

**Kỹ thuật Android:** Compose `LazyColumn` với paging và Navigation; Room cho nháp/outbox/read cursor; Firestore listener và transaction khử trùng `clientMessageId`; WorkManager upload có `WorkInfo` progress; CameraX `VideoCapture`/`Recorder`, Photo Picker, `MediaRecorder` và Media3 cho video/voice; AudioFocus dùng chung với C11; FCM (`T02b`) `NotificationCompat.MessagingStyle`/shortcut mở đúng kênh. Media trực tiếp do LiveKit SDK trong C11, không truyền video call bằng Firestore.

**Task triển khai.** **G3 sở hữu trọn vẹn 100%** engine, màn chat, thành phần media, thẻ vị trí, entity/repository và API (không cắt 8 điểm hỗ trợ chéo sang G5); tích hợp C11 (G1), C02 (G4) và C24 (G5) qua hợp đồng đóng băng sớm, không viết engine cuộc gọi thứ hai:
- **C25-T01.** Thiết kế `ChannelMembership`, loại kênh, giới hạn lịch sử và kiểm quyền từng tham chiếu.
- **C25-T02.** Làm danh sách kênh, mời/nhận lời, danh sách thành viên, rời/tắt thông báo.
- **C25-T03.** Làm chat real-time, phân trang, reply, tìm chữ trong tin đã tải và read cursor.
- **C25-T04.** Làm upload/outbox chống trùng, trạng thái và tiến độ, hủy/retry khi còn quyền.
- **C25-T05.** Tích hợp ảnh, video ngắn, voice note và quản lý audio focus với C11.
- **C25-T06.** Tích hợp thẻ tài liệu/công việc/vị trí (`LocationShareContract`), gọi trong app qua C11 (`CallLauncher`) và thẻ kết quả gọi.
- **C25-T07.** Làm lifecycle thu hồi/hết đợt, dọn cache và routing thông báo không lộ nội dung.

**Giới hạn và mở rộng.** Demo tối đa 6 người/kênh, ba loại kênh dùng chung engine, video call 1–1. Gọi nhóm, livestream, chia sẻ màn hình, mã hóa đầu cuối tự xây, dịch đồng thời và chuyển lời nói thành biên bản là Mở rộng, không tính vào cam kết. Firebase/Storage/RTC cần ngân sách và hạn mức; không khẳng định chat có mã hóa đầu cuối.

---

### **B. Dữ liệu thuốc và cách dùng AI thực tế**

Snapshot DAV được thu thập trong ngày 27/11/2026 gồm 55.030 bản ghi và ID duy nhất, 44.826 chuỗi tên khác nhau. File dữ liệu và FTS đã có 55.030 hàng. Có 18.790 hàng thiếu trường hàm lượng riêng, 6.247 hàng thiếu dạng và 192 hàng thiếu hoạt chất; app phải giữ null/nguồn, không dùng AI lấp các trường này như sự thật. Đó là bản thu thập kết quả công khai, không phải danh sách chứng minh mọi thuốc hiện được lưu hành hợp lệ [29].

Chỉ import các cột tra cứu cần thiết vào schema catalog: ID nguồn, tên gốc/tên chuẩn tìm, hoạt chất, hàm lượng, dạng, quy cách, nhà sản xuất, số đăng ký, cờ nguồn và ngày. Không đóng gói tất cả raw JSON/tài liệu vào APK. Bản SQLite đã chuẩn bị là dữ liệu nguồn, chưa có schema/identity hash Room của app; cần chuyển schema hoặc dùng catalog đọc riêng. Kiểm tra checksum/version và cân nhắc tải một lần qua mạng phù hợp trước demo.

| Tài liệu đầu vào | Trường được lấy khi có | Đích sau xác nhận |
|---|---|---|
| Đơn thuốc | Tên/hàm lượng/hướng dẫn/thời gian ghi trên đơn, cùng ảnh nguồn. | Prescription đã xác nhận $\rightarrow$ rà danh mục dùng $\rightarrow$ có thể lập lịch. |
| Bill mua | Tên hàng, số lượng/đơn vị, giá/ngày/nơi mua có ghi. | PurchaseDraft $\rightarrow$ đối soát quy cách/lô $\rightarrow$ ledger nhập; không tự lập lịch. |
| Nhập tay | Người dùng chọn ứng viên hoặc khai báo riêng, có trạng thái xác minh nguồn. | Danh mục cá nhân và tài liệu bổ sung khi cần. |

Pipeline đề xuất là OCR trên máy $\rightarrow$ tách dòng/trường $\rightarrow$ truy xuất ứng viên $\rightarrow$ đối chiếu nhiều thuộc tính $\rightarrow$ người dùng xác nhận. LLM có thể hỗ trợ tách JSON ở một số bố cục khi được đồng ý và có mạng, nhưng không phải nguồn thuốc/liều. Với nhập tay và đa số đối chiếu, FTS/tìm gần đúng đã giải quyết phần lớn công việc kỹ thuật mà không cần train model mới.

Để kiểm chứng C03, nhóm chuẩn bị tối thiểu 30 ảnh/tài liệu giả lập hoặc được phép dùng, có đơn và bill cùng ảnh khó. Gán nhãn chữ/trường/ID nếu đủ thông tin, chia tập theo tài liệu/bố cục để tránh bản sao lọt train/test. Báo tỷ lệ trích xuất đúng từng trường và tỷ lệ ứng viên đúng có trong top 5; chưa đặt một phần trăm thành công chưa đo được. Dữ liệu tên thuốc không thay bộ ảnh gán nhãn; không claim accuracy từ smoke test SQLite.

### **B1. Độ khó kỹ thuật của từng luồng**

Độ khó 1–5 đánh giá tính phức tạp và rủi ro kỹ thuật, còn điểm công việc 5/8/13/21 ước lượng khối lượng tương đối. Hai đại lượng không thay nhau. Mức 3 có liên kết/state ở UI, mức 4 có thiết bị/thuật toán hoặc nhiều nguồn, mức 5 có cạnh tranh quyền/trạng thái, RTC, lịch nền hoặc action AI cần kiểm soát. Điểm các luồng đã bao gồm adapter nghiệp vụ và test của chính luồng.

| Luồng | Độ khó và điểm | Phần quyết định độ khó |
|---|---|---|
| C01 | 4/5; 8 điểm | Liên kết tài liệu, nguồn, timeline có scope và bản sửa. |
| C02 | 5/5; 13 điểm | Grant theo thời gian/đợt, revoke và Call Policy. |
| C03 | 5/5; 13 điểm | Đơn/bill khác schema, nhiều ứng viên và trường thiếu. |
| C04 | 5/5; 13 điểm | Occurrence, idempotency, cạnh tranh ghi và bù tồn. |
| C05 | 5/5; 13 điểm | Kho chung, quyền người nhận, lô/vị trí, ledger và kiểm tồn cạnh tranh. |
| C06 | 4/5; 13 điểm | Chọn nguồn, preview/PDF và liên kết sau khám. |
| C07 | 4/5; 13 điểm | Đơn vị, aggregate, Canvas và vòng đời cảm biến. |
| C08 | 4/5; 13 điểm | Giai đoạn, hồ sơ liên kết và WHO đúng miền; không giữ sổ tiêm riêng. |
| C09 | 4/5; 13 điểm | Task/handoff bất biến, nguồn và receipt đa người. |
| C10 | 5/5; 13 điểm | Proposal revision, khóa ca xuyên gia đình và closure. |
| C11 | 5/5; 21 điểm | RTC media, incoming, vòng đời và revoke server. |
| C12 | 4/5; 8 điểm | Tổng hợp theo scope, snapshot và phát hiện nguồn cũ. |
| C13 | 4/5; 13 điểm | Hàng đợi việc khử trùng, action theo context, TalkBack và widget nhiều instance. |
| C14 | 5/5; 8 điểm | Voice lifecycle, validation, quyền/context/consent. |
| C15 | 4/5; 8 điểm | Nguồn/quyền nội dung, cache version, đọc/nghe. |
| C16 | 4/5; 8 điểm | Sinh trắc, bản mã, cleanup và loại trừ dữ liệu riêng. |
| C17 | 5/5; 13 điểm | So sánh đơn, ChangeSet/version hiệu lực và đối soát alarm. |
| C18 | 4/5; 8 điểm | Recipient/claim cạnh tranh, timeout và tình trạng liên hệ có nguồn. |
| C19 | 5/5; 13 điểm | Manifest, checkpoint, hash, mã hóa, ownership và mở tài liệu offline. |
| C20 | 4/5; 13 điểm | Goal version, aggregate theo nguồn/giai đoạn và sửa dữ liệu thực. |
| C21 | 4/5; 8 điểm | Chứng từ, nghi trùng, hẹn khác thực hiện và một nguồn sổ chung. |
| C22 | 4/5; 8 điểm | Interval thiết bị, custody, QR và bàn giao tình trạng. |
| C23 | 5/5; 13 điểm | Thay ca sau chốt, cạnh tranh chọn người, quyền và bàn giao nhất quán. |
| C24 | 5/5; 13 điểm | GPS, quyền runtime, location service, bản đồ, độ mới, phiên/grant/hết hạn và pin. |
| C25 | 5/5; 13 điểm | Kênh/membership, media lifecycle, upload/outbox, phân trang/read cursor, quyền theo nguồn và tích hợp call. |

### **C. Phân chia năm gói theo độ khó, khối lượng và vai trò kiêm nhiệm**

Ước lượng dùng điểm công việc tương đối cho luồng hoàn chỉnh, gồm Android, API cần có, tích hợp và test. Điểm không phải ngày hoặc điểm môn học. Nút điều khiển không thành một chức năng để cộng điểm; thao tác cơ bản nằm trong các luồng ở cả năm gói. Tải được kiểm tra lại sau thử nghiệm, đặc biệt RTC, nhắc và AI.

Để san phẳng workload trên cả 4 trục (**điểm code + nền**, **số luồng độ khó 5/5**, **tải vai trò kiêm nhiệm**, và **độ độc lập giữa 5 thành viên**), nhóm áp dụng 3 nguyên tắc phân bổ:
1. **Tách đôi cặp SDK nặng `C11` (WebRTC – 21đ) và `C25` (Chat/Media – 13đ)** sang hai gói khác nhau (G1 và G3), chỉ giao tiếp qua interface gọn `CallLauncher` gồm 3 hàm.
2. **Tách nền `T02` (8đ) thành 2 tiện ích độc lập không đụng code nhau:** `T02a` (*Local AlarmManager Scheduler* – 4đ) đi cùng cụm Thuốc/Tiêm (G2) và `T02b` (*FCM Push Router & Event Dispatcher* – 4đ) đi cùng BE Lead (G4).
3. **Xóa sạch việc hỗ trợ chéo (4đ ở C15, 8đ ở C25)** để mỗi luồng có 100% một chủ sở hữu, đồng thời phân bổ đều các vai trò quản trị/kỹ thuật cho cả 5 thành viên và cộng thẳng quỹ thời gian vai trò (~7–9 điểm quy đổi/người) vào tổng tải thực tế.

| Thành viên, gói & vai trò kiêm nhiệm | Năm luồng nghiệp vụ và công việc nền | Điểm Code + Nền | Số luồng 5/5 | Tải vai trò (~quy đổi) | Tổng tải thực tế & đầu ra |
|---|---|---:|---:|---:|---|
| **TV1 / G1 – Hồ sơ và liên lạc**<br>*(CI/CD & Release Lead: GitHub Actions, App Distribution, quản lý SDK/Key)* | `C01` (8) + `C11` (21) + `C16` (8) + `C18` (8) + `C19` (13) + `T01` Auth/Shell (3) | **61đ** | **2**<br>*(C11, C19)* | ~9đ | **~70đ** *(dư biên test máy thật C11)*.<br>S01/S11/S16/S18/S19. Hồ sơ, bảo mật, gọi hai chiều, hỗ trợ và bộ hồ sơ ngoại tuyến. |
| **TV2 / G2 – Thuốc và tiêm chủng**<br>*(QA Automation & Data Lead: Import 55k DAV, tạo bộ 30 ảnh test OCR, unit test)* | `C03` (13) + `C04` (13) + `C05` (13) + `C17` (13) + `C21` (8) + `T02a` AlarmManager Scheduler (4) | **64đ** | **4**<br>*(C03, C04, C05, C17 – cùng 1 miền Thuốc)* | ~7đ | **~71đ**.<br>S03/S04/S05/S17/S21. OCR/DAV, lịch thuốc, kho thuốc, chuyển đơn, sổ tiêm và nhắc cục bộ. |
| **TV3 / G3 – Theo dõi, hành trình khám và kênh trò chuyện**<br>*(PM + QC Manual/UAT Lead: Tracking tiến độ, viết test case UAT, seed data demo)* | `C06` (13) + `C07` (13) + `C08` (13) + `C20` (13) + `C25` (13) *(không giữ nền tảng: 0đ)* | **65đ** | **1**<br>*(C25)* | ~8đ | **~73đ** *(4 luồng 4/5 thuận lợi tạo nhanh bằng LLM)*.<br>S06/S07/S08/S20/S25. PDF khám, đồ thị/cảm biến, WHO, mục tiêu và kênh chat/media. |
| **TV4 / G4 – Chia sẻ, điều phối và hạ tầng sự kiện**<br>*(BE Lead + Security & BA Logic: Khung Cloud Functions, Rules bảo mật, chốt nghiệp vụ)* | `C02` (13) + `C09` (13) + `C10` (13) + `C22` (8) + `C23` (13) + `T02b` FCM Push Router (4) | **64đ** | **3**<br>*(C02, C10, C23)* | ~9đ | **~73đ**.<br>S02/S09/S10/S22/S23. Phân quyền/RBAC, công việc/bàn giao, ca, thiết bị, thay ca và push router. |
| **TV5 / G5 – Trải nghiệm, trợ lý và vị trí**<br>*(FE Lead + Design System/UX: Compose Theme, Base UI, chữ lớn/TalkBack, review UI)* | `C12` (8) + `C13` (13) + `C14` (8) + `C15` (8) + `C24` (13) + `T03` Room & Sync Core (13) | **63đ** | **2**<br>*(C14, C24)* | ~9đ | **~72đ**.<br>S12/S13/S14/S15/S24. Thẻ khẩn cấp, home/widget, AI/voice, bài đọc, bản đồ vị trí và sync core. |

Tổng điểm Code + Nền là $61 + 64 + 65 + 64 + 63 = 317$ điểm tương đối, trung bình $63,4$ điểm; độ lệch lớn nhất chỉ khoảng $3,8\%$ so với trung bình (đều hơn so với bản phân công gốc vốn lệch $5,7\%$). Mỗi gói đúng năm luồng chính; các phần nền `T01`, `T02a`, `T02b` và `T03` không cộng thêm vào số năm màn chức năng. Điểm tăng so với bản 16 luồng phản ánh phạm vi thật sự lớn hơn, không có nghĩa vẫn làm trong cùng thời gian.

**Lý do tối ưu hóa tính độc lập và cân bằng tải:**
- **Khép kín chuỗi nghiệp vụ nội gói:** G1 tự chủ chuỗi `Auth (T01)` $\rightarrow$ `Hồ sơ (C01)` $\rightarrow$ `Mã hóa Keystore (C16)` $\rightarrow$ `Bộ offline mã hóa (C19)` và `Trợ giúp (C18)` $\rightarrow$ `Gọi Video (C11)`. G2 tự chủ 100% chuỗi `OCR/DAV (C03)` $\rightarrow$ `Lịch thuốc (C04)` $\rightarrow$ `Kho thuốc (C05)` $\rightarrow$ `Chuyển đơn (C17)` $\rightarrow$ `Sổ tiêm (C21)` $\rightarrow$ `Nhắc cục bộ (T02a)`. G4 tự chủ 100% chuỗi `RBAC (C02)` $\rightarrow$ `Công việc (C09)` $\rightarrow$ `Đợt/Ca (C10)` $\rightarrow$ `Thay ca (C23)` $\rightarrow$ `Thiết bị (C22)` $\rightarrow$ `Server Push (T02b)`, dùng chung mẫu Firestore Transaction khóa trùng lịch.
- **Bảo vệ quỹ thời gian PM/QC:** G3 có điểm gốc 65đ nhưng chỉ có 1 luồng độ khó 5/5 (`C25`); 4 luồng còn lại (`C06`, `C07`, `C08`, `C20`) là dạng form/biểu đồ/PDF ít cạnh tranh phân tán, giúp TV3 giữ vững quỹ thời gian điều phối PM và chạy test UAT xuyên gói.
- **Cô lập giao tiếp liên gói bằng contract đóng băng sớm:** `C25` (G3) chỉ phụ thuộc 3 hợp đồng gọn (`AccessChecker` của G4, `CallLauncher` của G1, `LocationShareContract` của G5). Tương tự, G5 phát triển `C12`, `C13`, `C14` dựa trên fake repositories mà không phải chờ G1–G4 hoàn thành backend. Mỗi chủ miền tự viết Functions/adapter của mình.

**Tùy chọn tinh chỉnh cân bằng số luồng 5/5 (khi cần):** Dù 4 luồng 5/5 của G2 (`C03`, `C04`, `C05`, `C17`) nằm chung một miền nên tái sử dụng mạnh model và logic, nếu nhóm muốn san bằng tuyệt đối số luồng 5/5 giữa 5 thành viên thành `2 – 3 – 2 – 3 – 2`, có thể áp dụng đúng **1 phép hoán đổi 13đ $\leftrightarrow$ 13đ**: chuyển `C05` (Kho thuốc gia đình – 13đ, 5/5) từ G2 sang G3, và chuyển `C06` (Hành trình khám & PDF – 13đ, 4/5) từ G3 sang G2. Phép đổi này giữ nguyên tổng điểm (G2 vẫn 64đ, G3 vẫn 65đ), đưa `C06` về sát `C17` trong cùng gói G2, và chỉ phát sinh thêm 2 hợp đồng DTO gọn (`PurchaseDraft` và `IntakeDeductionEvent`) giữa G2 và G3.

Các điểm 13 cho C19/C24/C25 là ước lượng tạm với giới hạn demo, không chứng minh ba luồng khó bằng nhau. C24 và C25 chấm 5/5 vì vòng đời/quyền/media, cần thử sớm. Đây là ước lượng để chọn việc, không chứng minh năm người có tốc độ bằng nhau. Sau hai tuần nền, đo giờ thực tế, rủi ro và lịch học phần; nếu tải lệch trên khoảng 10–15% thì cân đối lại đầu việc nhưng vẫn giữ một chủ API/entity duy nhất cho từng luồng. Giữ giới hạn demo của cả 25 luồng trước khi thêm biến thể. Các phần chưa chạy đạt phải báo đúng, không dùng giao diện tĩnh để kết luận đã hoàn thành.

### **C1. Ranh giới sở hữu và hỗ trợ**

#### **G1 Hồ sơ và liên lạc (CI/CD & Release Lead)**
- **Sở hữu:** C01, C11, C16, C18, C19; các module `identity_profile`, `communication`, `private_space`, `help_requests` và `offline_packs`. `T01` là nền Auth/session. Kiêm quản lý CI/CD (GitHub Actions, App Distribution, cấu hình SDK/Key).
- **Phụ thuộc & giao tiếp:** G4 cung cấp FCM transport (`T02b`) và Contact/`canCall`/grant (`C02`). Upload dùng Document API, audio focus dùng chung giữa RTC, voice note và TTS. G1 giữ một state machine duy nhất cho cuộc gọi và cung cấp interface `CallLauncher` sớm cho G3 (`C25`).

#### **G2 Thuốc và tiêm chủng (QA Automation & Data Lead)**
- **Sở hữu:** C03, C04, C05, C17, C21; các module `medication`, `household_inventory`, `medication_transition` và `vaccination`. `T02a` (Local AlarmManager Scheduler) được cả nhóm dùng cho lịch nhắc cục bộ. C21 là chủ duy nhất dữ liệu tiêm. Kiêm quản lý dữ liệu DAV 55.030 dòng, bộ 30 ảnh test OCR và QA Automation/unit test.
- **Phụ thuộc & giao tiếp:** G1 cung cấp Document API; G4 cung cấp quyền hồ sơ/kho (`C02`) và push server (`T02b`). C05 có quyền kho riêng. Cung cấp DTO sổ tiêm cho C08 (G3) và báo cáo cho C06 (G3). T03 cùng mỗi chủ miền xử lý xung đột trong màn nghiệp vụ tương ứng, không tính thêm màn thứ 26.

#### **G3 Theo dõi, hành trình khám và kênh trò chuyện (PM + QC Manual/UAT Lead)**
- **Sở hữu:** C06, C07, C08, C20, C25; các module `visits_reports`, `health_tracking`, `maternal_child`, `self_care_goals` và `family_channels`. Không giữ phần nền tảng nào để bảo đảm quỹ thời gian cho vai trò PM (điều phối tiến độ) và QC Manual/UAT (kịch bản kiểm thử, seed data demo). Sở hữu trọn vẹn 100% engine chat, media đính kèm và thẻ vị trí trong C25.
- **Phụ thuộc & giao tiếp:** C20 nhận bằng chứng từ C07; C08 chỉ mở/đọc DTO C21 từ G2 (không tạo sổ tiêm trùng). C25 giao tiếp qua 3 contract đóng băng sớm: `AccessChecker` và `T02b` (G4), `CallLauncher` và Document API (G1), `LocationShareContract` (G5).

#### **G4 Chia sẻ, điều phối và hạ tầng sự kiện (BE Lead + Security & BA Logic)**
- **Sở hữu:** C02, C09, C10, C22, C23; các module `access_control`, `care_coordination`, `support_shifts`, `shared_assets` và `shift_replacement`. `T02b` (FCM Push Router & Event Dispatcher) phục vụ định tuyến push có kiểm quyền cho cả nhóm. Kiêm BE Lead (khung Cloud Functions, Security Rules chuẩn) và BA chốt logic nghiệp vụ.
- **Phụ thuộc & giao tiếp:** Ra Permission/Call Policy (`AccessChecker`) sớm ngay tuần 1. C10 giữ lịch và khóa ca; C23 gọi API chuyển tiếp của C10, không có bảng ca thứ hai. Mỗi chủ gói vẫn tự viết Functions thuộc miền của mình theo khung BE chuẩn do G4 thiết lập.

#### **G5 Trải nghiệm, trợ lý và vị trí (FE Lead + Design System/UX)**
- **Sở hữu:** C12, C13, C14, C15, C24; các module `family_experience`, `assistant`, `content` và `location_sharing`. `T03` là sync core, không viết toàn bộ adapter của nhóm. C13 gồm widget trong 13 điểm; C15 do G5 tự chủ trọn vẹn 100%; C24 có màn bản đồ và phiên chia sẻ thật. Kiêm FE Lead (Compose Theme, Design System, chế độ chữ lớn/TalkBack, review UI).
- **Phụ thuộc & giao tiếp:** C24 nhận grant từ G4; trả `shareId` và trạng thái phiên qua `LocationShareContract` cho G3 (`C25`), không chuyển toàn bộ GPS vào chat. C12/C13/C14 đọc DTO qua contract và fake repositories của các gói khác.

### **C2. Nền tảng cùng làm trong hai tuần đầu**

| Nền | Chủ trì và đầu ra | Trách nhiệm các thành viên khác |
|---|---|---|
| **T01** Auth và khung ứng dụng | **G1** chủ trì Auth/session (3 điểm). Cả nhóm thống nhất MVVM, Hilt, Navigation, profile context, lỗi và UI state. | Mỗi gói đăng ký route, fake repository và dọn state khi đổi tài khoản/hồ sơ. Điểm phần riêng đã nằm trong luồng. |
| **T02a** Nhắc cục bộ (Local AlarmManager Scheduler) | **G2** chủ trì AlarmManager Scheduler (4 điểm). Có schedule/update/cancel/reconcile, notification actions cục bộ, reboot/đổi giờ và capability quyền exact alarm. | G3/G4 truyền nguồn và thời hạn đặt nhắc cục bộ; G5 mở đúng action card từ notification. Không có call state thứ hai trong scheduler. |
| **T02b** Định tuyến sự kiện và Push (FCM Push Router & Event Dispatcher) | **G4** chủ trì FCM Push Router (4 điểm). Phát mã sự kiện từ máy chủ, kiểm tra quyền/phạm vi, điều phối sự kiện quá hạn và routing push không lộ dữ liệu nhạy cảm. | G1 gắn call category/state (C11) và yêu cầu trợ giúp (C18); G3 gắn kênh chat (C25); G2/G5 nhận sự kiện cập nhật dữ liệu/đồng bộ. |
| **T03** Room và đồng bộ | **G5** chủ trì sync core (13 điểm). Entity+outbox transaction, worker, backoff, response accepted/conflict/forbidden, cache account và UI trạng thái. | Mỗi gói sở hữu adapter/DTO/quy tắc idempotency cho dữ liệu mình; G4 kiểm quyền, G1 kiểm session. |

Hai tuần đầu phải có Room $\leftrightarrow$ Firestore tối thiểu, xác thực, mô hình vai trò/quyền, hạ tầng nhắc/thông báo và hợp đồng dữ liệu. G4 chốt `checkAccess`/`canCall` (`AccessChecker`), `T02b` và grant theo đợt ngay tuần 1; G2 chốt Local Scheduler (`T02a`), G5 chốt `SyncResult`/outbox (`T03`), G1 chốt `T01` và `CallLauncher`. Tuần 2 chạy ba tài khoản, một thao tác offline không lặp, một ca mẫu và một cuộc gọi video hai máy nếu môi trường đã cấu hình. Các phần thử chưa chạy được phải ghi lý do trước khi mở rộng UI.

### **C3. Hợp đồng API giữa các gói**

| Bên cung cấp | Interface cần chốt | Bên dùng và kiểm tra |
|---|---|---|
| **G1** | `Session`/`Profile`/`Document`/`Timeline`, `CallLauncher` (`createCall`/`acceptCall`/`endCall`), `HelpRequest`/`Claim` và `OfflinePack` manifest/download. | G3 gọi C11 từ C25 và dùng tài liệu/PDF; G2 lưu ảnh đơn/chứng từ tiêm; G5 đọc hồ sơ/thẻ. C19 dùng helper C16; Call luôn qua G4 `canCall`. |
| **G2** | `Prescription`/`MedicationSummary`/`MedicationAction`, kho (`Inventory`), `ChangeSet`, `Vaccination` (sổ tiêm) và Local Scheduler (`T02a`). | G5 thẻ/AI; G3 (C06 báo cáo/PDF và C08 đọc DTO sổ tiêm); G4 đặt/hủy nhắc cục bộ. Khử trùng thuốc theo `occurrenceId`. |
| **G3** | `HealthSummary`, `Child`/`Pregnancy`, `Goal`/`Evidence`, `Visit`/`Report` preview/render, và `Channel`/`Message`/`ReadCursor` (`C25`). | G5 thẻ/báo cáo và truyền `shareId` vào C25; G4 bàn giao; G1 gắn kết quả gọi C11/yêu cầu C18 vào thread C25. Khử trùng tin theo `clientMessageId`. `PrivateNote` không có trong DTO. |
| **G4** | `AccessChecker` (`checkAccess`/`canCall`/`AccessChanged`), `Contact`, `Task`/`Handoff`, `Engagement`/`Shift`/`replaceShift`/`Closure`, `AssetReservation`/`Custody`, và FCM Push Router (`T02b`). | Mọi request kiểm quyền và nhận sự kiện push; G1 ngắt RTC, G2 hủy nhắc, G3 khóa kênh/listener, G5 khóa dữ liệu và context. |
| **G5** | `Sync`/`ConflictEnvelope`, `Voice`, `Home`/`Widget`, `EmergencySummary`, `AI schema`, `Content`, và `LocationShareContract` (`create`/`update`/`stop`/`getVisible`). | Mỗi gói viết sync adapter/validator; G3 nhận `shareId` vào C25; G4 cấp phạm vi; G1 cung cấp call. Không gửi GPS vào AI. |

DTO là cấu trúc dữ liệu trao đổi, không phải copy entity của miền khác. API lấy actor từ token; response gồm mã lỗi ổn định, trạng thái và revision cần đối soát. Các lỗi tối thiểu: `unauthenticated`, `forbidden`, `expired`, `conflict`, `busy`, `notFound`, `network` và `retryable`. Chốt fake implementation sau schema để UI không chờ backend; fake phải gắn nhãn trong trình diễn.

### **D. Thiết kế dữ liệu và trạng thái dùng chung**

Mỗi bản ghi đồng bộ có `id`, `profileId` nếu thuộc hồ sơ, `actorId`, `revision`, `updatedAt` máy chủ và `tombstone` nếu xóa. Outbox có `operationId`/`requestId` cố định, `entityId`, `baseRevision`, `payload` và `retryState`. API transaction xác minh quyền và version; xung đột giữ bản chờ để người dùng xem lại, không chỉ so đồng hồ máy. Không để Room và Firestore SDK tự có hai hàng đợi độc lập cùng ghi một entity mà không đối soát.

Xử lý xung đột dùng chung: T03 trả base/local/server/revision và giữ nháp; màn miền hiển thị trường khác nhau, cho rà rồi xác nhận lại qua validator. Thuốc, tồn kho, ca và cuộc gọi dùng lệnh/hiệu chỉnh riêng, không merge tự do. G5 cung cấp component so sánh, mỗi chủ miền chịu trách nhiệm quy tắc; không có luồng phục hồi riêng cho C25 trong bản này.

Grant và CallPolicy được kiểm tra bằng giờ máy chủ, trạng thái đợt và scope. Listener/timer giúp cập nhật UI nhưng không là cơ chế bảo mật duy nhất. Khi foreground, mở push, gửi lệnh hoặc xuất tệp phải xác minh lại. Máy offline của người được chia sẻ khóa nội dung nhạy cảm và chờ kiểm tra lại; người hỗ trợ hết đợt không giữ quyền lịch sử sức khỏe của gia đình.

Màn hình tối thiểu phân biệt đang tải, rỗng, dữ liệu, lỗi, thiếu quyền, chờ đồng bộ và xung đột khi có thao tác tương ứng. Không ép ca nhận/call accept hoạt động offline. Nút retry không tự tạo `requestId` mới cho cùng tác dụng. Mã thời gian lưu UTC, lịch lặp có múi giờ, và đổi giờ máy phải đối soát nhắc mà không sửa thời điểm máy chủ đã ghi.

### **D1. Luồng gọi và thu hồi**

Call Policy $\rightarrow$ session $\rightarrow$ signaling/push (`T02b`) $\rightarrow$ accept có revision $\rightarrow$ token room cho đúng hai người $\rightarrow$ media. Server xử lý accept/cancel cạnh tranh và một phiên hợp lệ khi bận. Khi thu hồi giữa cuộc gọi, backend gọi RTC server ngắt participant/room, chặn token mới/refresh và phát trạng thái kết thúc. Chỉ chờ token hết hạn hoặc chỉ đóng UI không đủ. Backend/SDK mất kết nối là rủi ro phải đo, không hứa client offline cập nhật ngay.

### **D2. Nhắc quá hạn và giới hạn nền**

AlarmManager (`T02a`) là lịch cục bộ cho các thời điểm cần nhắc, WorkManager dành cho đối soát/đồng bộ không đúng giờ tuyệt đối. Sự kiện từ người khác dùng FCM (`T02b`); push gửi không chứng minh đã nhận. Mốc việc chưa phản hồi dùng tác vụ máy chủ có kiểm tra trạng thái và mã chống lặp; phương án Firebase có thể cần Functions/Cloud Scheduler và cấu hình thanh toán. Nhóm dự trù chi phí, không coi là dịch vụ luôn miễn phí. Test Doze/reboot, quyền exact alarm, thông báo tắt, đổi múi giờ và force-stop theo giới hạn thiết bị.

### **D3. Quan hệ giữa chín luồng bổ sung và nguồn dùng chung**

| Luồng | Bên cung cấp | Quy tắc tránh tính trùng |
|---|---|---|
| **C17** Đối chiếu đơn mới và chuyển tiếp lịch thuốc | `MedicationChangeSet`/`Line`, `SourceRevision` và `ScheduleTransition`. **G2 sở hữu**; đọc `Prescription` từ C03, gọi Command API của C04 và `T02a`. Giới hạn demo tối đa 10 dòng/chuyển tiếp để đo transaction và preview. | C03 nhập nguồn, C04 vận hành lịch. C17 có so sánh nguồn, ChangeSet và chuyển phiên bản có hiệu lực; không tính lại OCR hoặc từng alarm. |
| **C18** Yêu cầu trợ giúp và xác nhận người nhận trách nhiệm | `HelpRequest`, `RecipientAttempt`, `Claim` và `Resolution`; **G1 sở hữu**. C02 cung cấp Contact/Access, `T02b` gửi sự kiện, C11/C25 liên hệ và C09 nhận task theo thao tác riêng. | C09 là kế hoạch/task đã giao. C18 bắt đầu từ nhu cầu phát sinh, có recipient/claim chính và vòng đời yêu cầu; không tạo mỗi mức trợ giúp thành một tính năng. |
| **C19** Chuẩn bị bộ hồ sơ mang theo ngoại tuyến | Chọn hồ sơ của mình, tải tài liệu có tiến độ/checksum/mã hóa, xử lý thiếu tệp và mở bộ offline có nhãn ngày nguồn. **G1 sở hữu**. | T03 đồng bộ tự động; C19 do người dùng chuẩn bị bộ offline, không chứa note riêng hay GPS được chia sẻ. |
| **C20** Mục tiêu sinh hoạt và đánh giá tiến độ theo giai đoạn | `SelfCareGoal`, `GoalVersion`, `GoalPhase`, `ProgressProjection` và `EvidenceLink`. **G3 sở hữu** mục tiêu; số thực vẫn do C07 cung cấp, không copy thành nhật ký mới. Demo giới hạn ba kiểu tổng hợp: số bước, lượng nước do người dùng nhập và thời lượng ngủ. | C07 sở hữu dữ liệu thực, C09 sở hữu task giao người. C20 là mô hình mục tiêu định lượng và phép tổng hợp theo version/giai đoạn, không phải một nhật ký theo đối tượng khác. |
| **C21** Sổ tiêm chủng và đối soát lịch sử thực hiện | `VaccinationRecord`, `VaccinationPlan`, `PlannedDose` và `DuplicateReview`; **G2 sở hữu**. GF022 và `VaccinationEvent` từ C08 chuyển sang đây; C08 (G3) chỉ là nơi mở/lấy DTO. C06 xuất, `T02a` nhắc, C01 giữ tài liệu. | Mở rộng GF022 thành một sổ có chứng từ/đối soát/hẹn theo nguồn. Dữ liệu tiêm rút khỏi C08 và chỉ còn một chủ (G2), không đếm hai sổ người lớn/trẻ em. |
| **C22** Đặt mượn và bàn giao thiết bị chăm sóc dùng chung | `CareAsset`, `AssetReservation`, `CustodyEvent` và `ConditionReport`; **G4 sở hữu**. C05 không quản lý vật có thể cho mượn; C01 cung cấp tệp, C02 quyền và `T02a`/`T02b` nhắc/push. Demo 3–5 thiết bị gắn nhãn QR nhóm tự chuẩn bị. | C05 quản lý thuốc tiêu hao. C22 quản lý thiết bị tái sử dụng có interval mượn/trả, quyền giữ và tình trạng; không copy ledger thuốc. |
| **C23** Xử lý vắng ca và chuyển giao người hỗ trợ | `ReplacementRequest`, `ReplacementOffer` và `TransitionReceipt`; **G4 sở hữu**. C10 cung cấp `replaceShift` transaction và authority epoch, C02 cập nhật grant, C09 bàn giao và C11 đối soát call. Không có ledger lịch ca thứ hai. | C10 đặt lịch/đợt gốc. C23 giải quyết vắng sau khi chốt, nhận đề nghị và chuyển ca/quyền/bàn giao nhất quán; không đếm lại màn sửa ca. |
| **C24** Chia sẻ vị trí có thời hạn và tìm nhau trên bản đồ | Gửi điểm một lần hoặc bật chia sẻ 15/30/60 phút; xem bản đồ trong app, thời điểm/độ chính xác, dừng và mở Google Maps. **G5 sở hữu**. | C24 sở hữu GPS/phiên; C25 (G3) chỉ gửi tham chiếu `shareId`. Mở Google Maps là chỉ đường ngoài app, không thay màn bản đồ chính. |
| **C25** Kênh trò chuyện gia đình và chăm sóc trong ứng dụng | Kênh gia đình, 1–1 và chăm sóc dùng chung engine; chữ, ảnh, video ngắn, thoại, ngữ cảnh, vị trí; gọi video trong app qua C11 (`CallLauncher`). **G3 sở hữu**. | Nhắn tin cũ C19 chuyển hết về đây. C11 (G1) sở hữu media call; C25 (G3) sở hữu trọn vẹn tin, kênh, media đính kèm và read cursor. |

Kho thuốc C05 dùng `householdId`/kho/vị trí/lô; thiết bị C22 dùng reservation/custody. C21 (G2) giữ dữ liệu tiêm, C08 (G3) chỉ đọc cùng nguồn. C19 đóng gói hồ sơ của chính chủ, C24 quản lý phiên vị trí của thiết bị đang dùng; không đưa vị trí vào bộ offline. C25 (G3) là engine chat duy nhất, tham chiếu C11 (G1) cho gọi video và C24 (G5) cho vị trí. T03 phát hiện xung đột; mỗi chủ miền cung cấp validator và giao diện rà lại ngay tại màn nghiệp vụ, không tính thành luồng riêng.

### **D4. Thuật ngữ để nhóm đọc chung**

| Thuật ngữ | Cách hiểu trong tài liệu | Ví dụ |
|---|---|---|
| Luồng nghiệp vụ | Một mục tiêu có đầu vào, bước xử lý, trạng thái và đầu ra hoàn chỉnh. | C11 gồm nhận/gọi/media/kết thúc/lịch sử, không mỗi nút là một luồng. |
| Entity và repository | Entity là dữ liệu do miền sở hữu; repository là lớp đọc/ghi và áp dụng quy ước. | `MedicationUse` do G2 sở hữu, home chỉ đọc DTO. |
| Occurrence và `requestId` | Một lần dự kiến có mã riêng; `requestId` giữ nguyên khi gửi lại cùng tác dụng. | Retry xác nhận không tạo lần uống thứ hai. |
| Revision và xung đột | Phiên bản giúp nhận ra bản sửa dựa trên dữ liệu cũ. | Hai người sửa cùng version, bản sau cần xem lại. |
| Outbox và adapter | Hàng đợi trên máy; adapter là phần miền chuyển dữ liệu sang hợp đồng đồng bộ. | G5 làm khung, G2 tự làm adapter `IntakeRecord`. |
| RTC và signaling | RTC truyền âm thanh/hình; signaling điều phối mời/nhận/trạng thái. | Firestore báo session, không truyền video. |
| Thử kỹ thuật sớm | Một thử nghiệm nhỏ để đo khả năng tích hợp trước khi xây đủ màn. | Gọi hai máy thật trước UI lịch sử đẹp. |

### **E. Phương án triển khai**

### **E1. Mốc đầu ra**

| Mốc | Luồng chạy được | Điều kiện chuyển tiếp |
|---|---|---|
| Nền tuần 1–2 | Auth/quyền/Room/Sync/Scheduler (`T02a`/`T02b`) và RTC thử. | Ba tài khoản đúng quyền, outbox không lặp, nhắc thử và video hai chiều có bằng chứng hoặc giới hạn rõ. |
| Thuốc và thẻ | Nhập đơn/bill/tay $\rightarrow$ lịch/kho gia đình/sổ tiêm $\rightarrow$ đối chiếu chuyển đơn $\rightarrow$ thẻ/PDF. | Đúng nguồn/đơn vị, không suy thuốc đã dùng từ việc mua hoặc giờ nhắc. |
| Cộng tác và đợt | Mời $\rightarrow$ ca/task $\rightarrow$ hỗ trợ/thread/call $\rightarrow$ thay ca/bàn giao; mượn/trả thiết bị. | Chặn ca trùng, proposal cũ và quyền hết hạn; ngắt RTC liên quan. |
| Theo dõi và trải nghiệm | Dữ liệu/mẹ bé/mục tiêu/khám; home/widget/voice/AI/bài đọc; bộ offline. | Có đường nút bấm và nguồn rõ khi dịch vụ gián đoạn. |
| Tích hợp và đóng gói | APK, dữ liệu giả lập, catalog version, test/evidence và danh sách giới hạn. | Cài mới chạy được; không tính UI tĩnh, mock hoặc mở app ngoài là đã tích hợp thật. |

Năm gói tích hợp từng lát cắt: dữ liệu/adapter, quyền, rồi hành trình và lỗi. Giới hạn demo gồm 10 dòng chuyển đơn, 6 người/kênh, voice note 60 giây, video tin nhắn 30 giây/20 MB, cuộc gọi 1–1, phiên vị trí 15/30/60 phút và tối đa 3 phiên đang xem, 3 kiểu mục tiêu, 3–5 thiết bị và bộ offline 20 tệp/50 MB. Không bổ sung IoT, sàn thuê công khai, gọi nhóm, giám sát GPS 24/7 hoặc model nền vào cam kết.

Các mốc sau tuần nền gắn với lịch học phần thực tế, không hứa thời gian khi chưa biết số tuần và năng lực nhóm. Mỗi tuần chạy một luồng xuyên gói. Ưu tiên C03/C04/C11 và Permission/Sync vì rủi ro; sau khi đạt mới mở rộng số mẫu OCR, nguồn bài hoặc biến thể UI. Nếu một phần chưa đạt, ghi chính xác phần chưa đạt và phương án dự phòng, không đổi nghĩa điều kiện nghiệm thu.

### **E2. Rủi ro và phương án xử lý**

| Rủi ro | Đầu ra cần đo hoặc kiểm tra | Phương án dự phòng và giới hạn |
|---|---|---|
| RTC/SDK/mạng | Media hai máy, incoming theo API, revoke và release. | Giữ gọi điện hệ thống để liên hệ khi lỗi, nhưng C11 chưa đạt nếu video chưa chạy. |
| OCR/catalog | Ảnh mờ, tên viết tắt, nhiều biến thể và trường thiếu. | Sửa/nhập tay, giữ unknown và nguồn, không tự train hoặc bịa dữ liệu. |
| Nhắc nền | Doze/reboot, quyền tắt, force-stop và hãng máy. | Lịch trong app và giải thích khả năng; không cam kết đúng tuyệt đối. |
| AI/chi phí | Tiếng Việt, action validation, timeout và số lượt. | Giới hạn context, cache, đường nút bấm và fixture có nhãn; không hứa miễn phí lâu dài. |
| Dữ liệu/y tế | Scope/time/consent, rò qua summary, tệp hoặc RTC. | Dữ liệu giả lập, payload tối thiểu, không ghi media; rà điều kiện trước phát hành thật. |
| Tải giữa gói | 25 luồng lớn hơn bản 16; điểm dự kiến so với lịch và giờ thực tế sau thử. | Cân đối lại đầu việc nếu lệch trên 10–15% (có sẵn tùy chọn hoán đổi C05 $\leftrightarrow$ C06), giữ một chủ API/entity duy nhất; cắt mở rộng trước. |
| Vị trí/bản đồ/pin | GPS gần đúng/cũ, service bị dừng, mất mạng, cấu hình key và chi phí ghi/map. | Hiện thời điểm/độ chính xác, nút Dừng, hạn phiên máy chủ; giảm tần suất. Thẻ tọa độ/Google Maps là dự phòng; chưa có bản đồ thật thì C24 chưa hoàn thành. |
| Chat/media và tải tích hợp | Tệp lớn, quota Storage, audio focus, quyền hết hạn và C11/C24 chưa sẵn sàng. | Giới hạn 6 người, 30 giây/20 MB, paging; G3 làm chủ trọn vẹn chat/media (tách khỏi Thuốc G2 và WebRTC G1), chốt 3 contract (`AccessChecker`, `CallLauncher`, `LocationShareContract`) kèm fake API có nhãn rồi thay bằng API thật. Không thay video call bằng app ngoài. |

### **E3. Đối chiếu với danh mục 40 mục trước**

Các thao tác cũ được gom để giữ hành trình hoàn chỉnh. Những mục hạ tầng chuyển thành nền dùng chung. C06 dùng bản tổng hợp triệu chứng của C07; đó là một nguồn dữ liệu được dùng lại, không hai bản nhật ký giống nhau.

| Luồng hiện tại | Mã trước được gom | Kết quả tổ chức |
|---|---|---|
| C01 Hồ sơ sức khỏe liên kết và kho bằng chứng | GF002, GF006, GF007 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C02 Chia sẻ hồ sơ theo mục đích và thời hạn | GF004, GF005, GF003 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C03 Nhập thuốc đa nguồn và đối chiếu danh mục DAV | GF010, GF011 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C04 Điều phối đợt dùng thuốc và xác nhận từng lần | GF012, GF013 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C05 Kho thuốc gia đình và quản lý cấp phát theo lô | GF014 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C06 Hành trình khám và bộ thông tin mang theo | GF009, GF015, GF016, GF018 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C07 Nhật ký sức khỏe và đối chiếu diễn biến | GF017, GF018, GF023, GF024 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C08 Mốc chăm sóc mẹ bé và tăng trưởng có tham chiếu | GF019, GF020, GF021 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C09 Kế hoạch chăm sóc cộng tác và bàn giao theo nguồn | GF028, GF029, GF030 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C10 Tổ chức đợt hỗ trợ từ xa và phân ca | GF026, GF027 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C11 Gọi video âm thanh hai chiều gắn ngữ cảnh chăm sóc | GF031, GF032, GF033 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C12 Thẻ thông tin khẩn cấp và bản chia sẻ tối thiểu | GF008 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C13 Điều hành gia đình theo ngữ cảnh và widget dễ dùng | GF034 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C14 Trợ lý tiếng Việt và hành động được xác nhận | GF035, GF036 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C15 Bài đọc có nguồn và trải nghiệm nghe đọc | GF037 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C16 Không gian riêng tư và vòng đời dữ liệu cá nhân | GF025, GF038 | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C17 Đối chiếu đơn mới và chuyển tiếp lịch thuốc | Luồng bổ sung | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C18 Yêu cầu trợ giúp và xác nhận người nhận trách nhiệm | Luồng bổ sung | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C19 Chuẩn bị bộ hồ sơ mang theo ngoại tuyến | Bộ offline trước đây C24 | Chuyển trọn cho G1. |
| C20 Mục tiêu sinh hoạt và đánh giá tiến độ theo giai đoạn | Luồng bổ sung | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C21 Sổ tiêm chủng và đối soát lịch sử thực hiện | GF022 | GF022 chuyển về C21 (thuộc G2), C08 (G3) chỉ đọc DTO. |
| C22 Đặt mượn và bàn giao thiết bị chăm sóc dùng chung | Luồng bổ sung | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C23 Xử lý vắng ca và chuyển giao người hỗ trợ | Luồng bổ sung | Xem đặc tả luồng; các task/màn là thành phần bên trong. |
| C24 Chia sẻ vị trí có thời hạn và tìm nhau trên bản đồ | Luồng vị trí mới | Màn bản đồ và phiên chia sẻ thuộc G5. |
| C25 Kênh trò chuyện gia đình và chăm sóc trong ứng dụng | GF031–GF033 và nhắn tin trước đây C19 | Gom trọn gói chat vào G3 (tách khỏi miền Thuốc của G2 và WebRTC của G1); cuộc gọi vẫn tham chiếu C11 của G1 qua `CallLauncher`. |

| Mã trước | Vị trí hiện tại | Ghi chú |
|---|---|---|
| GF001 | T01 và C16 | Auth/session là nền; UI dữ liệu và cleanup theo chủ miền. |
| GF039 | T03 | Sync core có chủ trì (G5), adapter do từng gói tự làm. |
| GF040 | T02a (G2), T02b (G4) và C04/C11 | Engine nhắc cục bộ (`T02a`) và định tuyến sự kiện push (`T02b`) tách độc lập dùng chung, trạng thái nghiệp vụ do miền sở hữu. |

## **V. References**

Giữ các link nguồn của bản trước và bổ sung nguồn DAV/function calling, recorder, tiến độ tải, QR và Glance. Dữ liệu catalog đã được kiểm tra riêng trong gói dữ liệu ngày 27/11/2026. Các tài liệu SDK là căn cứ chọn kỹ thuật, không thay kiểm thử tích hợp; phiên bản và điều kiện dịch vụ phải được khóa sau thử nghiệm.

1. **[1] Course Outline and Notes.txt – yêu cầu đồ án CSC13009.**  
   https://drive.google.com/file/d/1FMPTr-qnqUK0diJS5uQGZyVqOxVbnm1T/view
2. **[2] World Health Organization – tài liệu sức khỏe.**  
   https://www.who.int/
3. **[3] UNICEF Parenting – tài liệu chăm sóc trẻ.**  
   https://www.unicef.org/parenting
4. **[4] Android Developers – tài liệu phát triển Android.**  
   https://developer.android.com/
5. **[5] Firebase – xác thực, dữ liệu và thông báo.**  
   https://firebase.google.com/docs
6. **[6] WHO Child Growth Standards – bảng và đường tham chiếu.**  
   https://www.who.int/tools/childgrowth-standards/standards
7. **[7] ML Kit Text Recognition trên Android.**  
   https://developers.google.com/ml-kit/vision/text-recognition/v2/android
8. **[8] Android Developers – đặt lịch bằng AlarmManager.**  
   https://developer.android.com/develop/background-work/services/alarms
9. **[9] Android Developers – SpeechRecognizer.**  
   https://developer.android.com/reference/android/speech/SpeechRecognizer
10. **[10] Android Developers – TextToSpeech.**  
    https://developer.android.com/reference/android/speech/tts/TextToSpeech
11. **[11] Android Developers – khả năng tiếp cận trong Compose.**  
    https://developer.android.com/codelabs/jetpack-compose-accessibility
12. **[12] Firebase – transaction và ghi dữ liệu nhất quán.**  
    https://firebase.google.com/docs/firestore/manage-data/transactions
13. **[13] MedlinePlus – tổ chức và quản lý thuốc.**  
    https://medlineplus.gov/ency/patientinstructions/000600.htm
14. **[14] National Institute on Aging – tìm nguồn thông tin sức khỏe đáng tin cậy.**  
    https://www.nia.nih.gov/health/healthy-aging/how-find-reliable-health-information-online
15. **[15] Android Developers – Health Connect.**  
    https://developer.android.com/health-and-fitness/health-connect
16. **[16] Android Developers – WorkManager.**  
    https://developer.android.com/develop/background-work/background-tasks/persistent
17. **[17] Android Developers – Android Keystore.**  
    https://developer.android.com/privacy-and-security/keystore
18. **[18] Firebase – Security Rules.**  
    https://firebase.google.com/docs/firestore/security/get-started
19. **[19] Luật Bảo vệ dữ liệu cá nhân số 91/2025/QH15.**  
    https://vanban.chinhphu.vn/?docid=214590&pageid=27160
20. **[20] Luật Khám bệnh chữa bệnh Điều 80.**  
    https://xaydungchinhsach.chinhphu.vn/toan-van-luat-152023-qh15-kham-benh-chua-benh-119231127164453959.htm
21. **[21] Google Play Developer Program Policy.**  
    https://support.google.com/googleplay/android-developer/answer/18265346
22. **[22] FDA Create and Keep a Medication List for Your Health.**  
    https://www.fda.gov/consumers/consumer-updates/create-and-keep-medication-list-your-health
23. **[23] Android Help Emergency information.**  
    https://support.google.com/android/answer/9319337
24. **[24] LiveKit Android quickstart.**  
    https://docs.livekit.io/transport/sdk-platforms/android/
25. **[25] LiveKit Access tokens and grants.**  
    https://docs.livekit.io/frontends/reference/tokens-grants/
26. **[26] Android Developers Core Telecom.**  
    https://developer.android.com/develop/connectivity/telecom/voip-app/telecom
27. **[27] Android Developers Foreground service types.**  
    https://developer.android.com/develop/background-work/services/fgs/service-types
28. **[28] Firebase AI Logic function calling.**  
    https://firebase.google.com/docs/ai-logic/function-calling
29. **[29] Cục Quản lý Dược công bố đăng ký thuốc.**  
    https://dichvucong.dav.gov.vn/congbothuoc/
30. **[30] Android Developers MediaRecorder.**  
    https://developer.android.com/media/platform/mediarecorder
31. **[31] Android Developers Observe worker progress.**  
    https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/observe
32. **[32] ML Kit Barcode Scanning Android.**  
    https://developers.google.com/ml-kit/vision/barcode-scanning/android
33. **[33] Android Developers Jetpack Glance.**  
    https://developer.android.com/develop/ui/compose/glance
34. **[34] Android Developers Manage and update GlanceAppWidget.**  
    https://developer.android.com/develop/ui/compose/glance/glance-app-widget
35. **[35] Google Maps Compose Library.**  
    https://developers.google.com/maps/documentation/android-sdk/maps-compose
36. **[36] Google Maps URLs Get Started.**  
    https://developers.google.com/maps/documentation/urls/get-started
37. **[37] Android Developers Restrictions on starting foreground services.**  
    https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start