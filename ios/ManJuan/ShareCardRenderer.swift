import UIKit

/// 漫卷 iOS 无水印古风诗词分享签渲染器（导出 1080x1440 高清 PNG 至相册）
enum ShareCardRenderer {
    static func renderAndSave(
        title: String,
        subtitle: String,
        body: String,
        paper: PaperTheme,
        font: CalligraphyFont,
        darkMode: Bool
    ) {
        let size = CGSize(width: 1080, height: 1440)
        let renderer = UIGraphicsImageRenderer(size: size)
        let image = renderer.image { ctx in
            let rect = CGRect(origin: .zero, size: size)
            if let bgPath = Bundle.main.path(forResource: paper.imageName(darkMode: darkMode), ofType: "png"),
               let bgImg = UIImage(contentsOfFile: bgPath) {
                bgImg.draw(in: rect)
            } else {
                (darkMode ? UIColor(red: 0.11, green: 0.12, blue: 0.10, alpha: 1) : UIColor(red: 0.96, green: 0.95, blue: 0.90, alpha: 1)).setFill()
                ctx.fill(rect)
            }

            // 宣纸阅读蒙层与边框
            (darkMode ? UIColor(red: 0.08, green: 0.09, blue: 0.08, alpha: 0.50) : UIColor(red: 0.98, green: 0.97, blue: 0.94, alpha: 0.48)).setFill()
            ctx.fill(CGRect(x: 72, y: 96, width: size.width - 144, height: size.height - 192))

            let borderCol = darkMode ? UIColor(red: 0.70, green: 0.75, blue: 0.65, alpha: 0.45) : UIColor(red: 0.36, green: 0.38, blue: 0.27, alpha: 0.45)
            borderCol.setStroke()
            let path = UIBezierPath(rect: CGRect(x: 88, y: 112, width: size.width - 176, height: size.height - 224))
            path.lineWidth = 3
            path.stroke()

            let ink = darkMode ? UIColor(red: 0.92, green: 0.91, blue: 0.87, alpha: 1) : UIColor(red: 0.17, green: 0.16, blue: 0.15, alpha: 1)
            let sub = darkMode ? UIColor(red: 0.65, green: 0.72, blue: 0.60, alpha: 1) : UIColor(red: 0.36, green: 0.38, blue: 0.27, alpha: 1)

            func uiFont(_ sz: CGFloat) -> UIFont {
                if let ps = font.postScriptName, let f = UIFont(name: ps, size: sz) { return f }
                return UIFont.systemFont(ofSize: sz)
            }

            let centerStyle = NSMutableParagraphStyle()
            centerStyle.alignment = .center
            centerStyle.lineSpacing = 18

            let titleAttr: [NSAttributedString.Key: Any] = [.font: uiFont(62), .foregroundColor: ink, .paragraphStyle: centerStyle]
            (title as NSString).draw(in: CGRect(x: 120, y: 185, width: size.width - 240, height: 150), withAttributes: titleAttr)

            let subAttr: [NSAttributedString.Key: Any] = [.font: uiFont(34), .foregroundColor: sub, .paragraphStyle: centerStyle]
            (subtitle as NSString).draw(in: CGRect(x: 120, y: 315, width: size.width - 240, height: 60), withAttributes: subAttr)

            let trimmed = body.count > 260 ? String(body.prefix(260)) + "……" : body
            let bodyAttr: [NSAttributedString.Key: Any] = [.font: uiFont(44), .foregroundColor: ink, .paragraphStyle: centerStyle]
            (trimmed as NSString).draw(in: CGRect(x: 130, y: 400, width: size.width - 260, height: 780), withAttributes: bodyAttr)

            // 朱砂小印「漫卷」
            let sealRect = CGRect(x: size.width - 210, y: size.height - 230, width: 76, height: 76)
            let sealColor = UIColor(red: 0.65, green: 0.23, blue: 0.17, alpha: 1)
            sealColor.setStroke()
            let sealBox = UIBezierPath(roundedRect: sealRect, cornerRadius: 8)
            sealBox.lineWidth = 4
            sealBox.stroke()
            let sealAttr: [NSAttributedString.Key: Any] = [.font: uiFont(28), .foregroundColor: sealColor, .paragraphStyle: centerStyle]
            ("漫卷" as NSString).draw(in: CGRect(x: sealRect.minX, y: sealRect.minY + 18, width: sealRect.width, height: 40), withAttributes: sealAttr)
        }
        UIImageWriteToSavedPhotosAlbum(image, nil, nil, nil)
    }
}
