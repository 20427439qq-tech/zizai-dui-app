import Foundation
private func canonicalChatLink(_ raw:String)->String?{
 guard let u=URL(string:raw),let host=u.host,!host.isEmpty,["https","http"].contains(u.scheme?.lowercased() ?? ""),u.user==nil,u.password==nil,u.port==nil||u.port==(u.scheme?.lowercased()=="https" ? 443:80),var parts=URLComponents(url:u,resolvingAgainstBaseURL:false)else{return nil}
 parts.scheme=u.scheme?.lowercased();parts.host=u.host?.lowercased()
 if parts.percentEncodedPath.isEmpty{parts.percentEncodedPath="/"}
 if parts.port==(parts.scheme=="https" ? 443:80){parts.port=nil}
 return parts.url?.standardized.absoluteString
}
public func chatLinks(_ text:String)->[String]{
 let pattern=#"https?://[^\s<>"'\u3000-\u303f\uff00-\uffef]+"#
 guard let regex=try? NSRegularExpression(pattern:pattern,options:.caseInsensitive)else{return[]}
 let ns=text as NSString;var result:[String]=[]
 for m in regex.matches(in:text,range:NSRange(location:0,length:ns.length)){
  var raw=ns.substring(with:m.range)
  while let c=raw.last,".,;:!?".contains(c){raw.removeLast()}
  while let c=raw.last,")] }".replacingOccurrences(of:" ",with:"").contains(c){raw.removeLast()}
  guard let value=canonicalChatLink(raw)else{continue}
  if !result.contains(value){result.append(value)}
  if result.count==3{break}
 }
 return result
}
public func standaloneChatLink(_ text:String)->Bool{let t=text.trimmingCharacters(in:.whitespacesAndNewlines);let links=chatLinks(t);return !t.contains(where:{$0.isWhitespace}) && links.count==1 && links.first==canonicalChatLink(t)}
