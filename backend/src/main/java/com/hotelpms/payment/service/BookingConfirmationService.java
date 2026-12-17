package com.hotelpms.payment.service;
import com.hotelpms.booking.repository.BookingRepository;
import com.hotelpms.booking.service.BookingService;
import com.hotelpms.payment.entity.PaymentStatus;
import com.hotelpms.payment.repository.PaymentAttemptRepository;
import com.hotelpms.shared.api.ApiException;
import java.io.*;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
@Transactional(readOnly=true)
public class BookingConfirmationService {
 private final BookingService bookings;
 private final PaymentAttemptRepository payments;
 public BookingConfirmationService(BookingService bookings,PaymentAttemptRepository payments){this.bookings=bookings;this.payments=payments;}
 public byte[] pdf(String code,Long actor,boolean operational){
  return pdf(code,actor,operational,null);
 }
 public byte[] pdf(String code,Long actor,boolean operational,byte[] arrivalQr){
  var booking=bookings.getBookingByCode(code,actor,operational);
  var payment=payments.findFirstByBookingIdAndStatusOrderByCreatedAtDesc(booking.id(),PaymentStatus.SUCCEEDED)
   .orElseThrow(()->new ApiException(HttpStatus.CONFLICT,"PAYMENT_REQUIRED","Chưa có thanh toán thành công"));
  var time=DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
  List<String> lines=List.of("HOTEL PMS - BOOKING CONFIRMATION","Booking confirmation - not a tax invoice",
   "Booking: "+booking.bookingCode(),"Status: "+booking.status(),"Arrival: "+time.format(booking.startAt())+" (UTC+07)",
   "Departure: "+time.format(booking.endAt())+" (UTC+07)","Guests: "+booking.guestCount(),
   "Base amount: "+booking.baseAmount().toPlainString()+" VND",
   "Membership discount: "+booking.discountAmount().toPlainString()+" VND",
   "Voucher: "+(booking.voucherCode()==null?"None":booking.voucherCode()),
   "Voucher discount: "+booking.voucherDiscountAmount().toPlainString()+" VND",
   "Payable: "+booking.payableAmount().toPlainString()+" VND",
   "Paid: "+payment.getRequestedAmount().toPlainString()+" VND",
   "Payment: "+payment.getProvider()+" #"+payment.getId(),"Paid at: "+time.format(payment.getSucceededAt())+" (UTC+07)");
  var buffet=booking.buffet();
  if(buffet!=null){
   lines=new java.util.ArrayList<>(lines);
   lines.add(9,"Breakfast buffet: "+buffet.guests()+" guests x "+buffet.dates().size()+" mornings x "
           +buffet.unitPrice().toPlainString()+" = "+buffet.amount().toPlainString()+" VND");
   lines.add(10,"Buffet dates: "+String.join(", ",buffet.dates().stream().limit(5).map(Object::toString).toList())
           +(buffet.dates().size()>5?" ... (see booking)":""));
  }
  try(var document=new PDDocument();var out=new ByteArrayOutputStream()){
   var page=new PDPage();document.addPage(page);
   try(var content=new PDPageContentStream(document,page)){
    content.beginText();content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA),12);
    content.setLeading(buffet==null?25:22);content.newLineAtOffset(48,735);
    for(String line:lines){content.showText(line);content.newLine();}
    content.endText();
    if(arrivalQr!=null){
     var qr=org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject.createFromByteArray(document,arrivalQr,"arrival");
     content.drawImage(qr,48,116,184,184);
     content.beginText();content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD),11);
     content.newLineAtOffset(48,98);content.showText("Check-in QR - keep private");content.endText();
    }
   }
   document.save(out);return out.toByteArray();
  }catch(IOException error){throw new UncheckedIOException(error);}
 }
}
